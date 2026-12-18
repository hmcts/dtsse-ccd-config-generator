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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Publishes case events as soon as they are committed, in the same way as the ES indexer. A trigger on
 * {@code ccd.message_queue_candidates} notifies {@value #CHANNEL}; {@link CcdCaseEventScheduler} remains the backstop.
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
  private static final int WAIT_MS = 1000;
  private static final int RECONNECT_DELAY_MS = 1000;

  private final DataSource dataSource;
  private final CcdCaseEventPublisher publisher;
  private final long brokerBackoffMs;
  private final AtomicBoolean terminated = new AtomicBoolean(false);
  private final AtomicBoolean running = new AtomicBoolean(false);
  private final ExecutorService worker =
      Executors.newSingleThreadExecutor(runnable -> new Thread(runnable, "ccd-servicebus-listener"));

  public CcdCaseEventNotificationListener(DataSource dataSource, CcdCaseEventPublisher publisher,
                                          @Value("${ccd.servicebus.broker-backoff-ms:10000}") long brokerBackoffMs) {
    this.dataSource = dataSource;
    this.publisher = publisher;
    this.brokerBackoffMs = brokerBackoffMs;
  }

  @Override
  public void start() {
    if (!terminated.get() && running.compareAndSet(false, true)) {
      worker.submit(this::listenAndPublish);
    }
  }

  @Override
  public void stop() {
    terminated.set(true);
    worker.shutdownNow();
    try {
      worker.awaitTermination(30, TimeUnit.SECONDS);
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
    }
  }

  @Override
  public boolean isRunning() {
    return running.get();
  }

  private void listenAndPublish() {
    try {
      while (!terminated.get()) {
        try (Connection connection = dataSource.getConnection()) {
          connection.setAutoCommit(true);
          try (Statement statement = connection.createStatement()) {
            statement.execute("LISTEN " + CHANNEL);
          }
          try {
            PGConnection pgConnection = connection.unwrap(PGConnection.class);
            log.info("CCD Service Bus publisher listening for PostgreSQL notifications on {}", CHANNEL);
            // Publishes once on connecting, to catch up, then on each notification.
            for (boolean notified = true; !terminated.get(); notified = waitForNotification(pgConnection)) {
              if (notified && !publish()) {
                // The broker looks unavailable. Notifications are held meanwhile and published after the wait.
                Thread.sleep(brokerBackoffMs);
              }
            }
          } finally {
            unlistenQuietly(connection);
          }
        } catch (Throwable ex) {
          if (terminated.get()) {
            log.debug("CCD Service Bus notification listener stopped after shutdown signal", ex);
          } else {
            log.warn("CCD Service Bus notification listener failed; reconnecting", ex);
            sleepBeforeReconnect();
          }
        }
      }
    } finally {
      running.set(false);
    }
  }

  private boolean waitForNotification(PGConnection pgConnection) throws SQLException {
    PGNotification[] notifications = pgConnection.getNotifications(WAIT_MS);
    return notifications != null && notifications.length > 0;
  }

  private boolean publish() {
    try {
      return publisher.publishPendingWithoutCleanup();
    } catch (RuntimeException ex) {
      log.error("CCD Service Bus publish after notification failed", ex);
      return false;
    }
  }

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

  private void sleepBeforeReconnect() {
    try {
      Thread.sleep(RECONNECT_DELAY_MS);
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
    }
  }
}
