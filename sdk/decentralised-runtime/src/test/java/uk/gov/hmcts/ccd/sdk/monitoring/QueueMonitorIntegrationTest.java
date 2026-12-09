package uk.gov.hmcts.ccd.sdk.monitoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import uk.gov.hmcts.ccd.sdk.config.DecentralisedFlywayAutoConfiguration;

/** Each test uses its own queue names, as instances coordinate through the shared database. */
@ExtendWith(OutputCaptureExtension.class)
class QueueMonitorIntegrationTest {

  private final ApplicationContextRunner runner = new ApplicationContextRunner()
      .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class, FlywayAutoConfiguration.class,
          DecentralisedFlywayAutoConfiguration.class, QueueMonitorAutoConfiguration.class))
      .withPropertyValues(
          "spring.datasource.url=jdbc:tc:postgresql:15-alpine:///queue-monitor?TC_DAEMON=true",
          "spring.datasource.driver-class-name=org.testcontainers.jdbc.ContainerDatabaseDriver",
          "ccd.sdk.queue-monitor.interval=100ms",
          "ccd.sdk.queue-monitor.heartbeat=100ms");

  @Test
  void logsEachQueuesState(CapturedOutput output) {
    runner.withBean("documents", QueueProbe.class, () -> probe("documents", Duration.ofHours(1),
            () -> new QueueStatus(3, Duration.ofMinutes(2), 1)))
        .run(context -> {
          awaitLog(output, "Monitoring CCD SDK queues [documents]");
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
  void logsAQueueThatIsFineOnlyAtEachHeartbeat(CapturedOutput output) {
    AtomicInteger checks = new AtomicInteger();
    runner.withPropertyValues("ccd.sdk.queue-monitor.heartbeat=1h")
        .withBean("quiet", QueueProbe.class, () -> probe("quiet", Duration.ofMinutes(5), () -> {
          checks.incrementAndGet();
          return new QueueStatus(0, Duration.ZERO, 0);
        }))
        .run(context -> {
          await().atMost(Duration.ofSeconds(5)).until(() -> checks.get() >= 5);
          assertThat(count(output, "CCD SDK queue quiet: ok")).isEqualTo(1);
        });
  }

  @Test
  void logsAnOverdueQueueAtEveryCheck(CapturedOutput output) {
    runner.withPropertyValues("ccd.sdk.queue-monitor.heartbeat=1h")
        .withBean("stuck", QueueProbe.class, () -> probe("stuck", Duration.ofMinutes(5),
            () -> new QueueStatus(1, Duration.ofMinutes(10), 0)))
        .run(context -> await().atMost(Duration.ofSeconds(5))
            .until(() -> count(output, "CCD SDK queue stuck: overdue") >= 5));
  }

  @Test
  void instancesTakeTurnsToCheckAQueue() {
    AtomicInteger checks = new AtomicInteger();
    Supplier<QueueStatus> counted = () -> {
      checks.incrementAndGet();
      return new QueueStatus(0, Duration.ZERO, 0);
    };
    ApplicationContextRunner instance = runner
        .withPropertyValues("ccd.sdk.queue-monitor.interval=500ms")
        .withBean("shared", QueueProbe.class, () -> probe("shared", Duration.ofMinutes(5), counted));

    instance.run(first -> instance.run(second -> {
      long started = System.nanoTime();
      await().pollDelay(Duration.ofSeconds(5)).until(() -> true);
      long intervals = Duration.ofNanos(System.nanoTime() - started).toMillis() / 500;
      // Each instance alone would check about once an interval; together they should not check much more.
      assertThat(checks.get()).isBetween(1, (int) (intervals * 1.5));
    }));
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
        .withBean("off", QueueProbe.class, () -> probe("off", Duration.ofHours(1),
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
    await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(output).contains(message));
  }

  private static int count(CapturedOutput output, String message) {
    Matcher matcher = Pattern.compile(Pattern.quote(message)).matcher(output.getOut());
    int count = 0;
    while (matcher.find()) {
      count++;
    }
    return count;
  }
}
