package uk.gov.hmcts.ccd.sdk.servicebus;

import java.sql.Connection;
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
public class CcdCaseEventNotificationListener implements SmartLifecycle {

  static final String CHANNEL = "ccd_message_queue_changed";
  // How long to wait for a notification before checking for shutdown; nothing is queried when it expires.
  private static final int WAIT_MS = 1000;
  private static final int RECONNECT_DELAY_MS = 1000;

  private final DataSource dataSource;
  private final CcdCaseEventPublisher publisher;
  private final CcdServiceBusProperties properties;
  private final AtomicBoolean running = new AtomicBoolean(false);
  private volatile boolean stopping;
  private ExecutorService worker;

  public CcdCaseEventNotificationListener(DataSource dataSource, CcdCaseEventPublisher publisher,
                                          CcdServiceBusProperties properties) {
    this.dataSource = dataSource;
    this.publisher = publisher;
    this.properties = properties;
  }

  @Override
  public void start() {
    if (!properties.isListenEnabled()) {
      log.info("CCD Service Bus notification listener disabled; publishing on the schedule only");
      return;
    }
    if (running.compareAndSet(false, true)) {
      stopping = false;
      worker = Executors.newSingleThreadExecutor(runnable -> new Thread(runnable, "ccd-servicebus-listener"));
      worker.submit(this::listen);
    }
  }

  @Override
  public void stop() {
    if (running.compareAndSet(true, false)) {
      stopping = true;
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

  private void listen() {
    while (!stopping) {
      try (Connection connection = dataSource.getConnection()) {
        connection.setAutoCommit(true);
        try (Statement statement = connection.createStatement()) {
          statement.execute("LISTEN " + CHANNEL);
        }
        PGConnection pgConnection = connection.unwrap(PGConnection.class);
        log.info("CCD Service Bus publisher listening for PostgreSQL notifications on {}", CHANNEL);

        while (!stopping) {
          PGNotification[] notifications = pgConnection.getNotifications(WAIT_MS);
          if (notifications != null && notifications.length > 0) {
            publish();
          }
        }
      } catch (Throwable ex) {
        if (stopping) {
          log.debug("CCD Service Bus notification listener stopped after shutdown signal", ex);
        } else {
          log.warn("CCD Service Bus notification listener failed; reconnecting", ex);
          sleepBeforeReconnect();
        }
      }
    }
  }

  private void publish() {
    try {
      publisher.publishPending();
    } catch (RuntimeException ex) {
      // Keep listening; the scheduled run retries whatever was left unpublished.
      log.error("CCD Service Bus publish after notification failed", ex);
    }
  }

  private void sleepBeforeReconnect() {
    try {
      Thread.sleep(RECONNECT_DELAY_MS);
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      stopping = true;
    }
  }
}
