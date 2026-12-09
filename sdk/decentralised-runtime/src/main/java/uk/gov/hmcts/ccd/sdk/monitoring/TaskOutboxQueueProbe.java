package uk.gov.hmcts.ccd.sdk.monitoring;

import java.time.Duration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Tasks waiting to be sent to Task Management. {@code task-management} registers it.
 */
public class TaskOutboxQueueProbe implements QueueProbe {

  // A task is aged from when it first became due, which its first claim records, so neither retries nor claims of a
  // task whose processing never finishes reset the clock. Tasks from before first_due_at fall back to their first
  // failure. A failed task with no next attempt has run out of retries. Timestamps are in the session's time zone.
  private static final String SQL = """
      select count(*) filter (where not exhausted) as waiting,
             extract(epoch from localtimestamp - min(due) filter (where not exhausted)) as oldest_due_seconds,
             count(*) filter (where exhausted) as failed
        from (
          select status = 'FAILED' and next_attempt_at is null as exhausted,
                 case when status = 'NEW' then coalesce(first_due_at, next_attempt_at, created)
                      else coalesce(
                        first_due_at,
                        (select min(h.created) from ccd.task_outbox_history h where h.task_outbox_id = o.id),
                        updated)
                 end as due
            from ccd.task_outbox o
           where status in ('NEW', 'PROCESSING', 'FAILED')
        ) outbox
      """;

  @Override
  public String queue() {
    return "task-management";
  }

  @Override
  public Duration defaultOverdueAfter() {
    return Duration.ofMinutes(15);
  }

  @Override
  public QueueStatus measure(JdbcTemplate jdbc) {
    return QueueStatus.query(jdbc, SQL);
  }
}
