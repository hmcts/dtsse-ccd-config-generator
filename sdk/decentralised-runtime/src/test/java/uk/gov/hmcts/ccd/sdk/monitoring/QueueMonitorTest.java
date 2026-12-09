package uk.gov.hmcts.ccd.sdk.monitoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@ExtendWith(OutputCaptureExtension.class)
class QueueMonitorTest {

  private final ApplicationContextRunner runner = new ApplicationContextRunner()
      .withConfiguration(AutoConfigurations.of(QueueMonitorAutoConfiguration.class))
      .withBean(DriverManagerDataSource.class)
      .withPropertyValues("ccd.sdk.queue-monitor.interval=100ms");

  @Test
  void logsEachQueueAtEveryCheck(CapturedOutput output) {
    runner.withBean("documents", QueueProbe.class, () -> probe("documents", Duration.ofHours(1),
            () -> new QueueStatus(3, Duration.ofMinutes(2), 1)))
        .run(context -> {
          awaitLog(output, "Monitoring CCD SDK queues [documents]");
          awaitLog(output, "INFO");
          awaitLog(output, "CCD SDK queue documents: ok, 3 waiting, oldest due 120s ago, 1 failed, limit 3600s");
        });
  }

  @Test
  void logsAnErrorWhileAQueueIsOverdue(CapturedOutput output) {
    AtomicReference<QueueStatus> status = new AtomicReference<>(new QueueStatus(5, Duration.ofMinutes(6), 0));
    runner.withBean("elasticsearch", QueueProbe.class,
            () -> probe("elasticsearch", Duration.ofMinutes(5), status::get))
        .run(context -> {
          awaitLog(output, "ERROR");
          awaitLog(output,
              "CCD SDK queue elasticsearch: overdue, 5 waiting, oldest due 360s ago, 0 failed, limit 300s");

          status.set(new QueueStatus(0, Duration.ZERO, 0));
          awaitLog(output, "CCD SDK queue elasticsearch: ok, 0 waiting");
        });
  }

  @Test
  void overdueLimitIsConfigurableByQueueName(CapturedOutput output) {
    runner.withPropertyValues("ccd.sdk.queue-monitor.overdue-after.service-bus=20m")
        .withBean("serviceBus", QueueProbe.class, () -> probe("service-bus", Duration.ofMinutes(5),
            () -> new QueueStatus(1, Duration.ofMinutes(10), 0)))
        .run(context -> awaitLog(output, "CCD SDK queue service-bus: ok, 1 waiting, oldest due 600s ago,"
            + " 0 failed, limit 1200s"));
  }

  @Test
  void keepsCheckingEveryQueueWhenOneCannotBeChecked(CapturedOutput output) {
    AtomicReference<RuntimeException> failure = new AtomicReference<>(new IllegalStateException("table moved"));
    Supplier<QueueStatus> failing = () -> {
      RuntimeException ex = failure.get();
      if (ex != null) {
        throw ex;
      }
      return new QueueStatus(0, Duration.ZERO, 0);
    };
    runner.withBean("broken", QueueProbe.class, () -> probe("broken", Duration.ofMinutes(5), failing))
        .withBean("working", QueueProbe.class, () -> probe("working", Duration.ofMinutes(5),
            () -> new QueueStatus(0, Duration.ZERO, 0)))
        .run(context -> {
          awaitLog(output, "CCD SDK queue broken: unchecked");
          awaitLog(output, "table moved");
          awaitLog(output, "CCD SDK queue working: ok");

          failure.set(null);
          awaitLog(output, "CCD SDK queue broken: ok");
        });
  }

  @Test
  void doesNotRunWithoutQueues() {
    runner.run(context -> assertThat(context.getBean(QueueMonitor.class).isRunning()).isFalse());
  }

  @Test
  void canBeTurnedOff() {
    runner.withPropertyValues("ccd.sdk.queue-monitor.enabled=false")
        .withBean("documents", QueueProbe.class, () -> probe("documents", Duration.ofHours(1),
            () -> new QueueStatus(0, Duration.ZERO, 0)))
        .run(context -> assertThat(context).doesNotHaveBean(QueueMonitor.class));
  }

  private static QueueProbe probe(String queue, Duration overdueAfter, Supplier<QueueStatus> status) {
    return new QueueProbe() {
      @Override
      public String queue() {
        return queue;
      }

      @Override
      public Duration defaultOverdueAfter() {
        return overdueAfter;
      }

      @Override
      public QueueStatus measure(JdbcTemplate jdbc) {
        return status.get();
      }
    };
  }

  private static void awaitLog(CapturedOutput output, String message) {
    await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(output).contains(message));
  }
}
