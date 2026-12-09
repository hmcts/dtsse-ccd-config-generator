package uk.gov.hmcts.ccd.sdk.monitoring;

import java.time.Duration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Measures one of the SDK's database-backed queues. A probe lives in the module that owns the queue's table, so the
 * table and its check change together. The module that works the queue registers it as a bean whenever the module is
 * included, so every instance of a service has the same probes, and {@link QueueMonitorAutoConfiguration} checks them
 * all. A module that does not otherwise need {@code decentralised-runtime} can depend on it {@code compileOnly} and
 * register its probe only when the probe's class is present.
 */
public interface QueueProbe {

  // The queue's name in logs and settings, such as elasticsearch.
  String queue();

  // How long an item may be due before the queue is reported as overdue, unless the service sets a limit.
  Duration defaultOverdueAfter();

  // Measures the queue now. Runs on the monitor's thread, with a query timeout set on jdbc.
  QueueStatus measure(JdbcTemplate jdbc);
}
