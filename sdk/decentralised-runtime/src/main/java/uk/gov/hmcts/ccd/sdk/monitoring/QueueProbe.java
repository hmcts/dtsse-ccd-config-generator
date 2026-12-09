package uk.gov.hmcts.ccd.sdk.monitoring;

import java.time.Duration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Measures one of the SDK's database-backed queues. A module that works a queue registers a probe for it alongside its
 * worker, and {@link QueueMonitorAutoConfiguration} checks every probe regularly, logging the result.
 */
public interface QueueProbe {

  // The queue's name in logs and settings, such as elasticsearch.
  String queue();

  // How long an item may be due before the queue is reported as overdue, unless the service sets a limit.
  Duration defaultOverdueAfter();

  // Measures the queue now. Runs on the monitor's thread, with a query timeout set on jdbc.
  QueueStatus measure(JdbcTemplate jdbc);
}
