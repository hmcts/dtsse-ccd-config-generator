# Queue monitoring

The SDK does some work in the background, from queues in the service's database. Case events keep succeeding while that
work is delayed, so the SDK checks every queue each minute and logs what it finds, for alerts in Log Analytics to act on.

| Queue | Work | Table | Table and check in | Worked by | Overdue after |
|---|---|---|---|---|---|
| `elasticsearch` | Indexing cases for search | `ccd.es_queue` | `decentralised-runtime` | `ccd-runtime-indexing` | 5 minutes |
| `service-bus` | Publishing case events to Azure Service Bus | `ccd.message_queue_candidates` | `decentralised-runtime` | `ccd-servicebus-support` | 5 minutes |
| `task-management` | Sending API-first tasks | `ccd.task_outbox` | `decentralised-runtime` | `task-management` | 15 minutes |
| `documents` | Rendering documents | `bundling.doc_job` | `doc-toolkit` | `doc-toolkit` | 1 hour |

A service checks the queues of the modules it includes, whether or not a given instance runs their workers; no setup is
needed. The checks have their own thread and read only the database, so they still report when a worker has stopped or
is stuck.

Bulk reindexing and delayed tasks only count as overdue once they are due. A task is aged from when it first became due,
however many times it has been retried or claimed again.

## How instances take turns

Every instance of a service has the same checks, so only one makes them each minute. Each instance tries to claim the
check by moving `ccd.queue_check.checked_at` on, which succeeds only if no instance has done so within the last minute.
The one that succeeds checks every queue. A stopped or stuck instance loses only the minute it claimed, and another
claims the next.

Other applications that share the service's database and include the same modules, such as scheduled jobs, would take
turns too and log under their own role name. Turn the monitor off in them with `ccd.sdk.queue-monitor.enabled=false`.

## Logs

Lines come from `uk.gov.hmcts.ccd.sdk.monitoring.QueueMonitor`.

**Every 5 minutes, one summary of every queue, at `INFO`:**

```
CCD SDK queues: documents: ok, 0 waiting, oldest due 0s ago, 0 failed, limit 3600s; elasticsearch: ok, 3 waiting, oldest due 4s ago, 0 failed, limit 300s
```

**Every minute, one line for each queue that is overdue, at `ERROR`:**

```
CCD SDK queue elasticsearch: overdue, 120 waiting, oldest due 412s ago, 0 failed, limit 300s
```

A queue that cannot be checked logs `CCD SDK queue elasticsearch: unchecked` at `ERROR`, with the exception, and shows
as `elasticsearch: unchecked` in the summary.

`failed` counts items given up on that need someone to look at them: Elasticsearch dead letters, and tasks out of
retries.

A service logs about 290 summary lines a day, however many queues and instances it has, plus the errors.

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

**Items have been given up on.** These stay until someone fixes them, so a lower severity suits. Run every 15 minutes
over the last 15 minutes:

```kusto
AppTraces
| where AppRoleName == "my-service" and Message startswith "CCD SDK queues: "
| mv-expand Item = extract_all(
    @"([a-z][a-z0-9-]*): (ok|overdue), (\d+) waiting, oldest due (\d+)s ago, (\d+) failed, limit (\d+)s", Message)
| project Queue = tostring(Item[0]), Failed = tolong(Item[4])
| summarize Failed = max(Failed) by Queue
| where Failed > 0
```

The same `extract_all` gives each queue's `Waiting` (`Item[2]`) and `OldestDue` (`Item[3]`), to chart a backlog over
time.

The alerts need the service's `INFO` logs in Application Insights, which the Application Insights Java agent sends by
default. Do not use these queues in liveness or readiness probes. A restart rarely clears a backlog, and Elasticsearch or
Service Bus being down should not take the service down with it.

## Configuration

```yaml
ccd:
  sdk:
    queue-monitor:
      enabled: true
      interval: 1m
      heartbeat: 5m
      queues:
        elasticsearch:
          enabled: true
          overdue-after: 5m
```

Each queue under `queues` takes `enabled` and `overdue-after`. Turn a queue off where its work is deliberately off, such
as an environment that does not index: new cases are still queued for indexing, so the queue would otherwise be
reported overdue.

## Adding a queue

A queue's check is a `QueueProbe`: the queue's name, its default overdue limit and a query for its state. The probe
lives in the module that owns the queue's table, next to its migrations, so a change to the table and to its check are
made together. The module that works the queue registers the probe as a bean whenever the module is included, so every
instance of the service has it. The monitor checks every probe and logs the results, so the alerts above cover the new
queue too.

A module that does not otherwise depend on `decentralised-runtime` can depend on it `compileOnly` and register the probe
only when the probe's class is on the classpath, as `ccd-runtime-indexing` does.

## Not covered

[Case jobs](job-utils.md) log an error each time a run fails and is retried. [Retain and dispose](retain-and-dispose.md)
runs on a schedule rather than from a queue.
