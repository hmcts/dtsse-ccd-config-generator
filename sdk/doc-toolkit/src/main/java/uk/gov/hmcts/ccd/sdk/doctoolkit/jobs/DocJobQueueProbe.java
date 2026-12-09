package uk.gov.hmcts.ccd.sdk.doctoolkit.jobs;

import java.time.Duration;
import org.springframework.jdbc.core.JdbcTemplate;
import uk.gov.hmcts.ccd.sdk.monitoring.QueueProbe;
import uk.gov.hmcts.ccd.sdk.monitoring.QueueStatus;

/** Documents waiting to be rendered, on instances that run the doc job worker. */
public class DocJobQueueProbe implements QueueProbe {

  // A job that is given up on is removed from the queue and reported to the service's DocJobHandler.
  private static final String SQL = """
      select count(*) as waiting,
             extract(epoch from now() - min(submitted_at)) as oldest_due_seconds,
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
