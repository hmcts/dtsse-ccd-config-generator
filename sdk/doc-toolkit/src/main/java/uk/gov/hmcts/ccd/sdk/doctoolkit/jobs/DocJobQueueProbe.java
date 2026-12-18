package uk.gov.hmcts.ccd.sdk.doctoolkit.jobs;

import java.time.Duration;
import org.springframework.jdbc.core.JdbcTemplate;
import uk.gov.hmcts.ccd.sdk.monitoring.QueueProbe;
import uk.gov.hmcts.ccd.sdk.monitoring.QueueStatus;

/** Documents waiting to be rendered. */
public class DocJobQueueProbe implements QueueProbe {

  // A job that is given up on is removed from the queue and reported to the service's DocJobHandler.
  // Only case events' jobs count towards how overdue the queue is: background work waits by design.
  private static final String SQL = """
      select count(*) as waiting,
             extract(epoch from now() - min(submitted_at) filter (where priority = 0))
               as oldest_due_seconds,
             0 as failed
        from bundling.doc_job
      """;

  @Override
  public String queue() {
    return "documents";
  }

  @Override
  public Duration defaultOverdueAfter() {
    return Duration.ofHours(1);
  }

  @Override
  public QueueStatus measure(JdbcTemplate jdbc) {
    return QueueStatus.query(jdbc, SQL);
  }
}
