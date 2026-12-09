package uk.gov.hmcts.ccd.sdk.monitoring;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.SmartLifecycle;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Regularly checks the queues this instance works and logs each one's state, as an error while it is overdue. It runs
 * on its own thread and reads only the database, so it still reports when a queue's worker has stopped or is stuck.
 * The log lines have a fixed format, for alerts to parse.
 */
@Slf4j
class QueueMonitor implements SmartLifecycle {

  private static final int QUERY_TIMEOUT_SECONDS = 10;

  private final JdbcTemplate jdbc;
  private final QueueMonitorProperties properties;
  private final List<QueueProbe> probes;
  private ScheduledExecutorService executor;

  QueueMonitor(DataSource dataSource, QueueMonitorProperties properties, List<QueueProbe> probes) {
    this.jdbc = new JdbcTemplate(dataSource);
    this.jdbc.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
    this.properties = properties;
    this.probes = probes;
  }

  @Override
  public synchronized void start() {
    if (probes.isEmpty() || executor != null) {
      return;
    }
    executor = Executors.newSingleThreadScheduledExecutor(task -> {
      Thread thread = new Thread(task, "ccd-queue-monitor");
      thread.setDaemon(true);
      return thread;
    });
    long interval = properties.getInterval().toMillis();
    executor.scheduleWithFixedDelay(() -> probes.forEach(this::check), interval, interval, TimeUnit.MILLISECONDS);
    log.info("Monitoring CCD SDK queues {}", probes.stream().map(QueueProbe::queue).toList());
  }

  @Override
  public synchronized void stop() {
    if (executor != null) {
      executor.shutdownNow();
      executor = null;
    }
  }

  @Override
  public synchronized boolean isRunning() {
    return executor != null;
  }

  private void check(QueueProbe probe) {
    try {
      QueueStatus status = probe.measure(jdbc);
      Duration limit = properties.overdueAfter(probe);
      boolean overdue = status.oldestDue().compareTo(limit) > 0;
      String line = "CCD SDK queue {}: {}, {} waiting, oldest due {}s ago, {} failed, limit {}s";
      Object[] args = {probe.queue(), overdue ? "overdue" : "ok", status.waiting(), status.oldestDue().toSeconds(),
          status.failed(), limit.toSeconds()};
      if (overdue) {
        log.error(line, args);
      } else {
        log.info(line, args);
      }
    } catch (Throwable ex) {
      // Anything let out of the scheduled task would cancel it, silently, for good.
      if (isRunning()) {
        log.error("CCD SDK queue {}: unchecked", probe.queue(), ex);
      }
    }
  }
}
