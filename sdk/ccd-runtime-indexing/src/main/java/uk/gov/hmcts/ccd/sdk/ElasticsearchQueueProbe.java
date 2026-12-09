package uk.gov.hmcts.ccd.sdk;

import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import uk.gov.hmcts.ccd.sdk.monitoring.QueueProbe;
import uk.gov.hmcts.ccd.sdk.monitoring.QueueStatus;

/** Cases waiting to be indexed, on instances that run the indexer. */
@ConditionalOnClass(name = "uk.gov.hmcts.ccd.sdk.monitoring.QueueProbe")
@ConditionalOnProperty(
    name = "ccd.sdk.decentralised.es-indexer.enabled",
    havingValue = "true",
    matchIfMissing = true)
@Component
class ElasticsearchQueueProbe implements QueueProbe {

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
