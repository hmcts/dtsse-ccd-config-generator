package uk.gov.hmcts.ccd.sdk.monitoring;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.SmartLifecycle;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Regularly checks the SDK's queues. It logs an error at every check for each queue that is overdue or cannot be
 * checked, and at each heartbeat a summary of every queue. It runs on its own thread and reads only the database, so it
 * still reports when a queue's worker has stopped or is stuck. The log lines have a fixed format, for alerts to parse.
 *
 * <p>Every instance of the service has the same probes, so they take turns: each interval, the first instance to claim
 * the check in {@code ccd.queue_check} checks every queue, and the others skip it.
 */
@Slf4j
class QueueMonitor implements SmartLifecycle {

  private static final int QUERY_TIMEOUT_SECONDS = 10;

  // A queue's state, the same in the error lines and the summary, for alerts to parse either.
  private static final String STATE = "%s: %s, %d waiting, oldest due %ds ago, %d failed, limit %ds";

  // Claims this interval's check unless another instance has. Row locking makes a concurrent claim wait for this one
  // and then find checked_at too recent, so only one instance gets a row back. Also says whether to log the summary.
  private static final String CLAIM = """
      update ccd.queue_check
         set checked_at = now(),
             summarised_at = case when summarised_at <= now() - make_interval(secs => ?) then now()
                                  else summarised_at end
       where checked_at <= now() - make_interval(secs => ?)
      returning summarised_at = now() as summarise
      """;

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
    executor.scheduleWithFixedDelay(this::poll, interval, interval, TimeUnit.MILLISECONDS);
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

  private void poll() {
    // Anything let out of the scheduled task would cancel it, silently, for good.
    try {
      List<Boolean> claim = jdbc.queryForList(CLAIM, Boolean.class, heartbeatAfterSeconds(), claimWindowSeconds());
      if (claim.isEmpty()) {
        return;
      }
      List<String> states = new ArrayList<>();
      for (QueueProbe probe : probes) {
        states.add(check(probe));
      }
      if (claim.getFirst()) {
        log.info("CCD SDK queues: {}", String.join("; ", states));
      }
    } catch (Throwable ex) {
      if (isRunning()) {
        log.error("CCD SDK queue check failed", ex);
      }
    }
  }

  private String check(QueueProbe probe) {
    try {
      QueueStatus status = probe.measure(jdbc);
      long limit = properties.overdueAfter(probe).toSeconds();
      long oldestDue = status.oldestDue().toSeconds();
      boolean overdue = oldestDue > limit;
      String state = STATE.formatted(probe.queue(), overdue ? "overdue" : "ok", status.waiting(), oldestDue,
          status.failed(), limit);
      if (overdue) {
        log.error("CCD SDK queue {}", state);
      }
      return state;
    } catch (Throwable ex) {
      // Errors too, such as a dependency's class not matching the one compiled against.
      if (isRunning()) {
        log.error("CCD SDK queue {}: unchecked", probe.queue(), ex);
      }
      return probe.queue() + ": unchecked";
    }
  }

  // Slightly less than the interval, so the instance that checked last can claim its next check.
  private double claimWindowSeconds() {
    return properties.getInterval().toMillis() * 0.8 / 1000;
  }

  // Slightly less than the heartbeat, so that checks landing a little early still log on time.
  private double heartbeatAfterSeconds() {
    return (properties.getHeartbeat().toMillis() - properties.getInterval().toMillis() * 0.2) / 1000;
  }
}
