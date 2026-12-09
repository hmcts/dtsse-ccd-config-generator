package uk.gov.hmcts.ccd.sdk.monitoring;

import java.time.Duration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Tasks waiting to be sent to Task Management. {@code task-management} registers it.
 */
public class TaskOutboxQueueProbe implements QueueProbe {

  // A task is due from when it was queued or, if delayed, from its first attempt. Claiming it records that as
  // first_due_at, which later claims and retries keep. A failed task with no next attempt has run out of retries.
  // Timestamps are in the session's time zone.
  private static final String SQL = """
      select count(*) filter (where not exhausted) as waiting,
             extract(epoch from localtimestamp
               - min(coalesce(first_due_at, next_attempt_at, created)) filter (where not exhausted))
               as oldest_due_seconds,
             count(*) filter (where exhausted) as failed
        from (
          select first_due_at, next_attempt_at, created, status = 'FAILED' and next_attempt_at is null as exhausted
            from ccd.task_outbox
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
