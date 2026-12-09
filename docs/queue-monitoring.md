# Queue monitoring

The SDK does some work in the background, from queues in the service's database. Case events keep succeeding while that
work is delayed, so the SDK checks every queue each minute and logs what it finds, for alerts in Log Analytics to act on.

| Queue | Work | Table | Overdue after |
|---|---|---|---|
| `elasticsearch` | Indexing cases for search | `ccd.es_queue` | 5 minutes |
| `service-bus` | Publishing case events to Azure Service Bus | `ccd.message_queue_candidates` | 5 minutes |
| `task-management` | Sending API-first tasks | `ccd.task_outbox` | 15 minutes |
| `documents` | Rendering documents | `bundling.doc_job` | 1 hour |

A service checks the queues of the modules it includes; no setup is needed. The checks read only the database, so they
still report when a worker has stopped or is stuck. A task is aged from when it first became due, however many times it
has been retried or claimed again.

Instances take turns, so the queues are checked once a minute whatever the number of instances. Other applications that
share the service's database and include the same modules, such as scheduled jobs, would take turns too and log under
their own role name, so turn the monitor off in them with `ccd.sdk.queue-monitor.enabled=false`.

## Logs

**Every 5 minutes, one summary of every queue, at `INFO`:**

```
CCD SDK queues: documents: ok, 0 waiting, oldest due 0s ago, 0 failed; elasticsearch: ok, 3 waiting, oldest due 4s ago, 0 failed
```

**Every minute, one line for each queue that is overdue, at `ERROR`:**

```
CCD SDK queue elasticsearch: overdue, 120 waiting, oldest due 412s ago, 0 failed
```

A queue that cannot be checked logs `CCD SDK queue elasticsearch: unchecked` at `ERROR`, with the exception, and shows
as `elasticsearch: unchecked` in the summary.

`failed` counts items that will not be retried: Elasticsearch dead letters, and tasks out of retries.

## Alerts

Create these as Azure Monitor log alerts (scheduled query rules) on the service's Application Insights, in its
infrastructure repository. Replace `my-service` with the service's role name.

**A queue is overdue or cannot be checked.** Run every 5 minutes over the last 5 minutes and alert on any result:

```kusto
union AppTraces, AppExceptions
| where AppRoleName == "my-service" and SeverityLevel >= 3
| where Message startswith "CCD SDK queue " or tostring(Properties["Logger Message"]) startswith "CCD SDK queue "
```

**A queue is not being checked.** Catches the service, or its checks, not running. List the queues the service works,
run every 5 minutes over the last 15 minutes and alert on any result:

```kusto
let expected = datatable(Queue: string)["elasticsearch", "service-bus"];
let seen = AppTraces
| where AppRoleName == "my-service" and Message startswith "CCD SDK queues: "
| mv-expand Queue = extract_all(@"([a-z][a-z0-9-]*): (?:ok|overdue),", Message) to typeof(string)
| distinct Queue;
expected
| join kind=leftanti seen on Queue
```

**Items have failed.** These stay until someone fixes them, so a lower severity suits. Run every 15 minutes over the
last 15 minutes:

```kusto
AppTraces
| where AppRoleName == "my-service" and Message startswith "CCD SDK queues: "
| mv-expand Item = extract_all(@"([a-z][a-z0-9-]*): (?:ok|overdue), \d+ waiting, oldest due \d+s ago, (\d+) failed",
    Message)
| project Queue = tostring(Item[0]), Failed = tolong(Item[1])
| summarize Failed = max(Failed) by Queue
| where Failed > 0
```

Do not use these queues in liveness or readiness probes. A restart rarely clears a backlog, and Elasticsearch or
Service Bus being down should not take the service down with it.

## Configuration

```yaml
ccd:
  sdk:
    queue-monitor:
      enabled: true
      interval: 1m
      heartbeat: 5m
      overdue-after:
        elasticsearch: 5m
```
