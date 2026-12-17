package uk.gov.hmcts.ccd.sdk.taskmanagement;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleSupplier;

/**
 * Exponential backoff for task outbox rows that Task Management rejected or could not be reached for.
 *
 * <p>Each delay is jittered: it falls somewhere between half and all of the exponential delay. When Task
 * Management is down, every row that fails in the same poll would otherwise come due at the same instant
 * and all be retried together, so the service hits Task Management with the whole backlog the moment it
 * recovers.
 *
 * <p>With no {@code max-delay} configured the delay stops growing at {@link #UNCAPPED_CEILING}, so the
 * backoff cannot overflow however many attempts a row makes.
 */
public class TaskOutboxRetryPolicy {

  /**
   * The largest delay used when no {@code max-delay} is configured.
   */
  static final Duration UNCAPPED_CEILING = Duration.ofDays(1);

  private final int maxAttempts;
  private final double multiplier;
  private final long initialDelayMillis;
  private final long maxDelayMillis;
  private final DoubleSupplier random;

  public TaskOutboxRetryPolicy(TaskManagementProperties properties) {
    this(properties, () -> ThreadLocalRandom.current().nextDouble());
  }

  TaskOutboxRetryPolicy(TaskManagementProperties properties, DoubleSupplier random) {
    this.maxAttempts = properties.getOutbox().getRetry().getMaxAttempts();
    this.multiplier = properties.getOutbox().getRetry().getMultiplier();
    this.initialDelayMillis = properties.getOutbox().getRetry().getInitialDelay().toMillis();
    long configuredMax = properties.getOutbox().getRetry().getMaxDelay().toMillis();
    this.maxDelayMillis = configuredMax > 0 ? configuredMax : UNCAPPED_CEILING.toMillis();
    this.random = random;
  }

  public int getMaxAttempts() {
    return maxAttempts;
  }

  public LocalDateTime nextAttemptAt(int attemptCount, LocalDateTime now) {
    if (maxAttempts > 0 && attemptCount >= maxAttempts) {
      return null;
    }
    double exponential = initialDelayMillis * Math.pow(multiplier, Math.max(0, attemptCount - 1));
    double capped = Double.isFinite(exponential) ? Math.min(exponential, maxDelayMillis) : maxDelayMillis;
    double jittered = capped / 2 + random.getAsDouble() * capped / 2;
    return now.plus(Math.round(jittered), ChronoUnit.MILLIS);
  }
}
