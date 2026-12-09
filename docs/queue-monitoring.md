# Queue monitoring

The SDK does some work in the background, from queues in the service's database. Case events keep succeeding while that
work is delayed, so the SDK checks each queue every minute and logs its state, for alerts in Log Analytics to act on.
Instances take turns, so each queue is checked about once a minute however many instances the service runs.

| Queue | Work | Table | Table and check in | Worked by | Overdue after |
|---|---|---|---|---|---|
| `elasticsearch` | Indexing cases for search | `ccd.es_queue` | `decentralised-runtime` | `ccd-runtime-indexing` | 5 minutes |
| `service-bus` | Publishing case events to Azure Service Bus | `ccd.message_queue_candidates` | `decentralised-runtime` | `ccd-servicebus-support` | 5 minutes |
| `task-management` | Sending API-first tasks | `ccd.task_outbox` | `decentralised-runtime` | `task-management` | 15 minutes |
| `documents` | Rendering documents | `bundling.doc_job` | `doc-toolkit` | `doc-toolkit` | 1 hour |

An instance checks the queues whose workers it runs; no setup is needed. The checks have their own thread and read only
the database, so they still report when a worker has stopped or is stuck.

Bulk reindexing and delayed tasks only count as overdue once they are due. Tasks being retried are aged from their first
failure.

## Logs

Each queue's state is logged from `uk.gov.hmcts.ccd.sdk.monitoring.QueueMonitor`: at `ERROR` at every check while it
is overdue, and otherwise at `INFO` every 5 minutes. That is about 290 lines a day for each queue, whatever the number
of instances.

```
CCD SDK queue elasticsearch: ok, 3 waiting, oldest due 4s ago, 0 failed, limit 300s
CCD SDK queue elasticsearch: overdue, 120 waiting, oldest due 412s ago, 0 failed, limit 300s
```

`failed` counts items given up on that need someone to look at them: Elasticsearch dead letters, and tasks out of
retries.

Each interval, the first instance to claim a queue in `ccd.queue_check` checks it and the others skip it, so another
instance takes over when one stops. If a queue cannot be checked, the instance trying logs
`CCD SDK queue elasticsearch: unchecked` at `ERROR`, with the exception.

## Alerts

Create these as Azure Monitor log alerts (scheduled query rules) on the service's Application Insights, in its
infrastructure repository. Replace `my-service` with the service's role name.

**A queue is overdue or cannot be checked.** Run every 5 minutes over the last 5 minutes and alert on any result:

```kusto
union AppTraces, AppExceptions
| where AppRoleName == "my-service" and SeverityLevel >= 3
| where Message startswith "CCD SDK queue " or tostring(Properties["Logger Message"]) startswith "CCD SDK queue "
```

**A queue is not being checked.** Catches the service, or the checks, not running. Expects at least one line per
queue every 5 minutes. List the queues the service works,
run every 5 minutes over the last 15 minutes and alert on any result:

```kusto
let expected = datatable(Queue: string)["elasticsearch", "service-bus"];
let seen = AppTraces
| where AppRoleName == "my-service" and Message startswith "CCD SDK queue "
| parse Message with "CCD SDK queue " Queue ": " *
| distinct Queue;
expected
| join kind=leftanti seen on Queue
```

**Items have been given up on.** These stay until someone fixes them, so a lower severity suits. Run every 15 minutes
over the last 15 minutes:

```kusto
AppTraces
| where AppRoleName == "my-service" and Message startswith "CCD SDK queue "
| parse Message with "CCD SDK queue " Queue ": " Status ", " Waiting: long " waiting, oldest due " OldestDue: long
    "s ago, " Failed: long " failed, limit " Limit: long "s"
| summarize Failed = max(Failed) by Queue
| where Failed > 0
```

The same `parse` charts a queue's backlog over time.

These alerts need the service's `INFO` logs in Application Insights, which the Application Insights Java agent sends by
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
      overdue-after:
        elasticsearch: 5m
        service-bus: 5m
        task-management: 15m
        documents: 1h
```

## Adding a queue

A queue's check is a `QueueProbe`: the queue's name, its default overdue limit and a query for its state. The probe
lives in the module that owns the queue's table, next to its migrations, so a change to the table and to its check are
made together. The module that works the queue registers the probe as a bean alongside its worker, under the same
conditions, so only instances running the worker check it. `decentralised-runtime` checks every registered probe and
logs the results, so the alerts above cover the new queue too.

A worker module that does not otherwise depend on `decentralised-runtime` can depend on it `compileOnly` and register
the probe only when the probe's class is on the classpath, as `ccd-runtime-indexing` does.

## Not covered

[Case jobs](job-utils.md) log an error each time a run fails and is retried. [Retain and dispose](retain-and-dispose.md)
runs on a schedule rather than from a queue.
