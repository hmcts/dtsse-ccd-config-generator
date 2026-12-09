package uk.gov.hmcts.ccd.sdk.taskmanagement;

import java.time.Duration;
import org.springframework.jdbc.core.JdbcTemplate;
import uk.gov.hmcts.ccd.sdk.monitoring.QueueProbe;
import uk.gov.hmcts.ccd.sdk.monitoring.QueueStatus;

/**
 * Tasks waiting to be sent to Task Management, on instances that run {@link TaskOutboxPoller}.
 */
class TaskOutboxQueueProbe implements QueueProbe {

  // Every attempt moves next_attempt_at, so a retried item is aged from its first failure instead.
  // A failed item with no next attempt has run out of retries. Timestamps are in the session's time zone.
  private static final String SQL = """
      select count(*) filter (where not exhausted) as waiting,
             extract(epoch from localtimestamp - min(due) filter (where not exhausted)) as oldest_due_seconds,
             count(*) filter (where exhausted) as failed
        from (
          select status = 'FAILED' and next_attempt_at is null as exhausted,
                 case when status = 'NEW' then coalesce(next_attempt_at, created)
                      else coalesce(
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
