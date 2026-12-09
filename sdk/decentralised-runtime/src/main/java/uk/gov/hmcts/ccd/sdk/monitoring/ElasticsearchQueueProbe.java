package uk.gov.hmcts.ccd.sdk.monitoring;

import java.time.Duration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Cases waiting to be indexed. {@code ccd-runtime-indexing} registers it on instances that run the indexer.
 */
public class ElasticsearchQueueProbe implements QueueProbe {

  // Bulk reindexing enqueues with a future enqueued_at, so it is not due until then.
  // Cases Elasticsearch rejected stay in the dead letter queue until someone fixes them.
  private static final String SQL = """
      select count(*) as waiting,
             extract(epoch from now() - min(enqueued_at)) as oldest_due_seconds,
             (select count(*) from ccd.es_dead_letter_queue) as failed
        from ccd.es_queue
      """;

  @Override
  public String queue() {
    return "elasticsearch";
  }

  @Override
  public Duration defaultOverdueAfter() {
    return Duration.ofMinutes(5);
  }

  @Override
  public QueueStatus measure(JdbcTemplate jdbc) {
    return QueueStatus.query(jdbc, SQL);
  }
}
