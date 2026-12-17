package uk.gov.hmcts.ccd.sdk.taskmanagement;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class TaskOutboxRetryPolicyTest {

  private static final LocalDateTime NOW = LocalDateTime.of(2026, 1, 1, 12, 0);

  @Test
  void delayDoublesFromTheInitialDelayAtTheTopOfTheJitterRange() {
    TaskOutboxRetryPolicy policy = new TaskOutboxRetryPolicy(new TaskManagementProperties(), () -> 1.0);

    assertThat(policy.nextAttemptAt(1, NOW)).isEqualTo(NOW.plusSeconds(1));
    assertThat(policy.nextAttemptAt(2, NOW)).isEqualTo(NOW.plusSeconds(2));
    assertThat(policy.nextAttemptAt(4, NOW)).isEqualTo(NOW.plusSeconds(8));
  }

  @Test
  void jitterNeverTakesTheDelayBelowHalf() {
    TaskOutboxRetryPolicy policy = new TaskOutboxRetryPolicy(new TaskManagementProperties(), () -> 0.0);

    assertThat(policy.nextAttemptAt(4, NOW)).isEqualTo(NOW.plusSeconds(4));
  }

  @Test
  void rowsFailingTogetherDoNotAllComeDueTogether() {
    TaskOutboxRetryPolicy policy = new TaskOutboxRetryPolicy(new TaskManagementProperties());

    long distinct = IntStream.range(0, 50)
        .mapToObj(i -> policy.nextAttemptAt(10, NOW))
        .distinct()
        .count();

    assertThat(distinct).isGreaterThan(1);
  }

  @Test
  void delayIsCappedAtMaxDelay() {
    TaskOutboxRetryPolicy policy = new TaskOutboxRetryPolicy(new TaskManagementProperties(), () -> 1.0);

    assertThat(policy.nextAttemptAt(1_000, NOW)).isEqualTo(NOW.plusMinutes(5));
  }

  @Test
  void anUncappedDelayStopsGrowingInsteadOfOverflowing() {
    TaskManagementProperties properties = new TaskManagementProperties();
    properties.getOutbox().getRetry().setMaxDelay(Duration.ZERO);
    TaskOutboxRetryPolicy policy = new TaskOutboxRetryPolicy(properties, () -> 1.0);

    assertThat(policy.nextAttemptAt(Integer.MAX_VALUE, NOW))
        .isEqualTo(NOW.plus(TaskOutboxRetryPolicy.UNCAPPED_CEILING));
  }

  @Test
  void retriesStopAtMaxAttempts() {
    TaskManagementProperties properties = new TaskManagementProperties();
    properties.getOutbox().getRetry().setMaxAttempts(3);
    TaskOutboxRetryPolicy policy = new TaskOutboxRetryPolicy(properties);

    assertThat(policy.nextAttemptAt(2, NOW)).isNotNull();
    assertThat(policy.nextAttemptAt(3, NOW)).isNull();
  }
}
