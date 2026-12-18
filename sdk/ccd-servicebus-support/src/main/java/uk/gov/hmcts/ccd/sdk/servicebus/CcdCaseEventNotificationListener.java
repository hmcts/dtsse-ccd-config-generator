package uk.gov.hmcts.ccd.sdk.servicebus;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import lombok.extern.slf4j.Slf4j;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Publishes case events as soon as they are committed, rather than waiting for the next scheduled run.
 *
 * <p>A trigger on {@code ccd.message_queue_candidates} notifies {@value #CHANNEL} when messages are inserted, and
 * PostgreSQL delivers the notification once the inserting transaction commits. A notification that is missed, for
 * example while this listener reconnects, is picked up by {@link CcdCaseEventScheduler}.
 */
@Component
@Slf4j
@ConditionalOnProperty(
    name = {"spring.jms.servicebus.enabled", "ccd.servicebus.scheduler-enabled"},
    havingValue = "true"
)
@ConditionalOnBooleanProperty(name = "ccd.servicebus.listen-enabled", matchIfMissing = true)
public class CcdCaseEventNotificationListener implements SmartLifecycle {

  static final String CHANNEL = "ccd_message_queue_changed";
  // How long to wait for a notification before checking for shutdown; nothing is queried when it expires.
  private static final long WAIT_MS = 1000;
  private static final long RECONNECT_DELAY_MS = 1000;
  // While the broker looks unavailable, publishing waits this long rather than retrying on every commit.
  private static final long BROKER_BACKOFF_MS = 10_000;

  private final DataSource dataSource;
  private final CcdCaseEventPublisher publisher;
  private final long brokerBackoffMs;
  private final AtomicBoolean running = new AtomicBoolean(false);
  private AtomicBoolean stopWorker;
  private ExecutorService worker;
  // Only touched by the worker thread.
  private long backOffUntil;
  private boolean notified;

  @Autowired
  public CcdCaseEventNotificationListener(DataSource dataSource, CcdCaseEventPublisher publisher) {
    this(dataSource, publisher, BROKER_BACKOFF_MS);
  }

  CcdCaseEventNotificationListener(DataSource dataSource, CcdCaseEventPublisher publisher, long brokerBackoffMs) {
    this.dataSource = dataSource;
    this.publisher = publisher;
    this.brokerBackoffMs = brokerBackoffMs;
  }

  @Override
  public void start() {
    if (running.compareAndSet(false, true)) {
      // Each worker has its own flag, so one that outlives stop() still ends rather than running alongside the next.
      AtomicBoolean stop = new AtomicBoolean(false);
      stopWorker = stop;
      worker = Executors.newSingleThreadExecutor(runnable -> new Thread(runnable, "ccd-servicebus-listener"));
      worker.submit(() -> listen(stop));
    }
  }

  @Override
  public void stop() {
    if (running.compareAndSet(true, false)) {
      stopWorker.set(true);
      worker.shutdownNow();
      try {
        if (!worker.awaitTermination(30, TimeUnit.SECONDS)) {
          log.warn("CCD Service Bus notification listener did not stop within 30s");
        }
      } catch (InterruptedException ex) {
        Thread.currentThread().interrupt();
      }
    }
  }

  @Override
  public boolean isRunning() {
    return running.get();
  }

  private void listen(AtomicBoolean stop) {
    while (!stop.get()) {
      try (Connection connection = dataSource.getConnection()) {
        connection.setAutoCommit(true);
        try (Statement statement = connection.createStatement()) {
          statement.execute("LISTEN " + CHANNEL);
        }
        try {
          PGConnection pgConnection = connection.unwrap(PGConnection.class);
          log.info("CCD Service Bus publisher listening for PostgreSQL notifications on {}", CHANNEL);

          // Catches up on anything committed while not listening.
          notified = true;
          while (!stop.get()) {
            long backOffRemaining = backOffUntil - System.currentTimeMillis();
            if (notified && backOffRemaining <= 0) {
              notified = false;
              publish();
              continue;
            }
            // getNotifications(0) would block until a notification arrives, so always wait at least 1ms.
            long waitMs = notified ? Math.max(1, Math.min(WAIT_MS, backOffRemaining)) : WAIT_MS;
            PGNotification[] notifications = pgConnection.getNotifications((int) waitMs);
            if (notifications != null && notifications.length > 0) {
              notified = true;
            }
          }
        } finally {
          unlistenQuietly(connection);
        }
      } catch (Throwable ex) {
        if (stop.get()) {
          log.debug("CCD Service Bus notification listener stopped after shutdown signal", ex);
        } else {
          log.warn("CCD Service Bus notification listener failed; reconnecting", ex);
          sleepBeforeReconnect(stop);
        }
      }
    }
  }

  private void publish() {
    boolean brokerAvailable = false;
    try {
      brokerAvailable = publisher.publishPendingWithoutCleanup();
    } catch (RuntimeException ex) {
      log.error("CCD Service Bus publish after notification failed", ex);
    }
    if (!brokerAvailable) {
      backOffUntil = System.currentTimeMillis() + brokerBackoffMs;
    }
  }

  // The connection goes back to the pool, so it must not stay subscribed.
  private void unlistenQuietly(Connection connection) {
    try {
      if (!connection.isClosed()) {
        try (Statement statement = connection.createStatement()) {
          statement.execute("UNLISTEN " + CHANNEL);
        }
      }
    } catch (SQLException ex) {
      log.debug("Failed to unlisten CCD Service Bus notification channel", ex);
    }
  }

  private void sleepBeforeReconnect(AtomicBoolean stop) {
    try {
      Thread.sleep(RECONNECT_DELAY_MS);
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      stop.set(true);
    }
  }
}
