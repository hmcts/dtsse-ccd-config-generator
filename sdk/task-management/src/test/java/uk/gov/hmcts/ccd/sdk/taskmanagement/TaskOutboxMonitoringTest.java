package uk.gov.hmcts.ccd.sdk.taskmanagement;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import uk.gov.hmcts.ccd.sdk.monitoring.TaskOutboxQueueProbe;

class TaskOutboxMonitoringTest {

  @Test
  void monitorsTheOutboxEvenWhereThisInstanceDoesNotPoll() {
    new ApplicationContextRunner()
        .withUserConfiguration(TaskManagementAutoConfiguration.TaskOutboxMonitoring.class)
        .withPropertyValues("task-management.outbox.poller.enabled=false")
        .run(context -> assertThat(context).hasSingleBean(TaskOutboxQueueProbe.class));
  }
}
