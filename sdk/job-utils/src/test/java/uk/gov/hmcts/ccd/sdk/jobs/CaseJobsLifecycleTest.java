package uk.gov.hmcts.ccd.sdk.jobs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import uk.gov.hmcts.ccd.sdk.SystemEventExecutor;

class CaseJobsLifecycleTest {

  @Test
  void stopIsNoOpWhenNeverStarted() {
    CaseJobsAutoConfiguration.CaseJobs jobs = new CaseJobsAutoConfiguration.CaseJobs(
        () -> null, Map.of(), Duration.ofMinutes(1));

    jobs.stop();

    assertThat(jobs.isRunning()).isFalse();
  }

  @Test
  void stopRestoresInterruptWhenAwaitIsInterrupted() throws Exception {
    CaseJobRunner runner = mock(CaseJobRunner.class);
    CaseJob job = job("mark-cases");
    CaseJobsAutoConfiguration.CaseJobs jobs = new CaseJobsAutoConfiguration.CaseJobs(
        () -> runner, Map.of(job, "1"), Duration.ofHours(1));
    jobs.start();
    assertThat(jobs.isRunning()).isTrue();

    Thread.currentThread().interrupt();
    jobs.stop();

    assertThat(Thread.interrupted()).isTrue();
    assertThat(jobs.isRunning()).isFalse();
    verify(runner).stop();
  }

  @Test
  void runAllKeepsPollingAfterAJobThrows() throws Exception {
    CaseJobRunner runner = mock(CaseJobRunner.class);
    CaseJob job = job("mark-cases");
    AtomicInteger attempts = new AtomicInteger();
    CountDownLatch secondAttempt = new CountDownLatch(1);
    doAnswer(invocation -> {
      if (attempts.incrementAndGet() == 1) {
        throw new IllegalStateException("boom");
      }
      secondAttempt.countDown();
      return null;
    }).when(runner).run(eq(job), eq("1"));

    CaseJobsAutoConfiguration.CaseJobs jobs = new CaseJobsAutoConfiguration.CaseJobs(
        () -> runner, Map.of(job, "1"), Duration.ofMillis(20));
    jobs.start();
    assertThat(secondAttempt.await(5, TimeUnit.SECONDS)).isTrue();
    jobs.stop();

    verify(runner, atLeastOnce()).run(job, "1");
  }

  @Test
  void emptyRunsSupplierReturnsNull() throws Exception {
    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(CaseJobsAutoConfiguration.class))
        .withBean(DataSource.class, () -> mock(DataSource.class))
        .withBean(CaseJob.class, () -> job("mark-cases"))
        .run(context -> {
          CaseJobsAutoConfiguration.CaseJobs jobs = context.getBean(CaseJobsAutoConfiguration.CaseJobs.class);
          Field runners = CaseJobsAutoConfiguration.CaseJobs.class.getDeclaredField("runners");
          runners.setAccessible(true);
          @SuppressWarnings("unchecked")
          Supplier<CaseJobRunner> supplier = (Supplier<CaseJobRunner>) runners.get(jobs);
          assertThat(supplier.get()).isNull();
        });
  }

  @Test
  void rejectsInvalidJobNames() {
    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(CaseJobsAutoConfiguration.class))
        .withBean(DataSource.class, () -> mock(DataSource.class))
        .withBean(SystemEventExecutor.class, () -> mock(SystemEventExecutor.class))
        .withBean(CaseJob.class, () -> job("BAD_NAME"))
        .run(context -> assertThat(context).hasFailed().getFailure()
            .rootCause().hasMessageContaining("must be unique"));
  }

  @Test
  void rejectsDuplicateJobNames() {
    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(CaseJobsAutoConfiguration.class))
        .withBean(DataSource.class, () -> mock(DataSource.class))
        .withBean(SystemEventExecutor.class, () -> mock(SystemEventExecutor.class))
        .withBean("first", CaseJob.class, () -> job("mark-cases"))
        .withBean("second", CaseJob.class, () -> job("mark-cases"))
        .run(context -> assertThat(context).hasFailed().getFailure()
            .rootCause().hasMessageContaining("must be unique"));
  }

  @Test
  void rejectsBlankRunIdsWithoutRegisteringTheJob() {
    CaseJobRunner runner = mock(CaseJobRunner.class);
    doThrow(new AssertionError("should not run")).when(runner).run(any(), any());

    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(CaseJobsAutoConfiguration.class))
        .withPropertyValues("ccd.jobs.run.mark-cases= ")
        .withBean(DataSource.class, () -> mock(DataSource.class))
        .withBean(SystemEventExecutor.class, () -> mock(SystemEventExecutor.class))
        .withBean(CaseJob.class, () -> job("mark-cases"))
        .run(context -> {
          CaseJobsAutoConfiguration.CaseJobs jobs = context.getBean(CaseJobsAutoConfiguration.CaseJobs.class);
          jobs.start();
          jobs.stop();
          assertThat(jobs.isRunning()).isFalse();
        });
  }

  private static CaseJob job(String name) {
    return new CaseJob() {
      @Override
      public String name() {
        return name;
      }

      @Override
      public Set<String> caseTypes() {
        return Set.of("PCS");
      }

      @Override
      public CaseJobOutcome apply(CaseMetadata metadata) {
        return CaseJobOutcome.applied();
      }
    };
  }
}
