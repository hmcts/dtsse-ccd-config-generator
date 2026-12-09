package uk.gov.hmcts.ccd.sdk.taskmanagement;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import uk.gov.hmcts.ccd.sdk.monitoring.TaskOutboxQueueProbe;

class TaskOutboxMonitoringTest {

  private final ApplicationContextRunner runner = new ApplicationContextRunner()
      .withUserConfiguration(TaskManagementAutoConfiguration.TaskOutboxMonitoring.class);

  @Test
  void monitorsTheOutboxWhereThePollerRuns() {
    runner.run(context -> assertThat(context).hasSingleBean(TaskOutboxQueueProbe.class));
  }

  @Test
  void doesNotMonitorTheOutboxWhereThePollerIsOff() {
    runner.withPropertyValues("task-management.outbox.poller.enabled=false")
        .run(context -> assertThat(context).doesNotHaveBean(TaskOutboxQueueProbe.class));
  }
}
