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
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Publishes pending case events every poll interval, and as soon as they are committed, in the same way as the ES
 * indexer: a trigger on {@code ccd.message_queue_candidates} notifies {@value #CHANNEL}, which ends the wait early.
 * A notification that is missed is picked up by the next poll.
 */
@Component
@Slf4j
@ConditionalOnProperty(
    name = {"spring.jms.servicebus.enabled", "ccd.servicebus.scheduler-enabled"},
    havingValue = "true"
)
public class CcdCaseEventPoller implements SmartLifecycle {

  static final String CHANNEL = "ccd_message_queue_changed";
  private static final int RECONNECT_DELAY_MS = 1000;
  private static final int WAIT_SLICE_MS = 1000;

  private final DataSource dataSource;
  private final CcdCaseEventPublisher publisher;
  private final CcdServiceBusProperties properties;
  private final AtomicBoolean terminated = new AtomicBoolean(false);
  private final AtomicBoolean running = new AtomicBoolean(false);
  private final ExecutorService worker =
      Executors.newSingleThreadExecutor(runnable -> new Thread(runnable, "ccd-servicebus-poller"));

  public CcdCaseEventPoller(DataSource dataSource, CcdCaseEventPublisher publisher,
                            CcdServiceBusProperties properties) {
    this.dataSource = dataSource;
    this.publisher = publisher;
    this.properties = properties;
  }

  @Override
  public void start() {
    if (!terminated.get() && running.compareAndSet(false, true)) {
      worker.submit(this::pollAndListen);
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

  private void pollAndListen() {
    long pollMs = properties.getPollInterval().toMillis();
    try {
      while (!terminated.get()) {
        try (Connection connection = properties.isListenEnabled() ? listen() : null) {
          PGConnection notifications = connection == null ? null : connection.unwrap(PGConnection.class);
          try {
            while (!terminated.get()) {
              if (!publish() || notifications == null) {
                // Polling only, or the broker looks unavailable. Notifications are held meanwhile.
                Thread.sleep(pollMs);
              } else {
                awaitNotification(notifications, pollMs);
              }
            }
          } finally {
            unlistenQuietly(connection);
          }
        } catch (Throwable ex) {
          if (terminated.get()) {
            log.debug("CCD Service Bus poller stopped after shutdown signal", ex);
          } else {
            log.warn("CCD Service Bus poller failed; restarting", ex);
            sleepBeforeReconnect();
          }
        }
      }
    } finally {
      running.set(false);
    }
  }

  // Waits in short slices, as a wait for notifications is not interrupted by shutdown.
  private void awaitNotification(PGConnection connection, long pollMs) throws SQLException {
    long deadline = System.currentTimeMillis() + pollMs;
    while (!terminated.get() && System.currentTimeMillis() < deadline) {
      PGNotification[] notifications = connection.getNotifications(WAIT_SLICE_MS);
      if (notifications != null && notifications.length > 0) {
        return;
      }
    }
  }

  private Connection listen() throws SQLException {
    Connection connection = dataSource.getConnection();
    try (Statement statement = connection.createStatement()) {
      connection.setAutoCommit(true);
      statement.execute("LISTEN " + CHANNEL);
    } catch (SQLException ex) {
      connection.close();
      throw ex;
    }
    log.info("CCD Service Bus publisher listening for PostgreSQL notifications on {}", CHANNEL);
    return connection;
  }

  /** Returns false if the broker looks unavailable. */
  private boolean publish() {
    try {
      return publisher.publishPendingCaseEvents();
    } catch (RuntimeException ex) {
      log.error("CCD Service Bus publish failed", ex);
      return false;
    }
  }

  private void unlistenQuietly(Connection connection) {
    try {
      if (connection != null && !connection.isClosed()) {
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
