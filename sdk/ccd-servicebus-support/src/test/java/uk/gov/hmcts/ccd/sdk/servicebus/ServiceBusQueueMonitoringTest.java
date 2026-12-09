package uk.gov.hmcts.ccd.sdk.servicebus;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import uk.gov.hmcts.ccd.sdk.monitoring.ServiceBusQueueProbe;

class ServiceBusQueueMonitoringTest {

  private final ApplicationContextRunner runner = new ApplicationContextRunner()
      .withUserConfiguration(ServiceBusQueueMonitoring.class)
      .withPropertyValues("spring.jms.servicebus.enabled=true");

  @Test
  void monitorsTheQueueWhereTheSchedulerRuns() {
    runner.withPropertyValues("ccd.servicebus.scheduler-enabled=true")
        .run(context -> assertThat(context).hasSingleBean(ServiceBusQueueProbe.class));
  }

  @Test
  void doesNotMonitorTheQueueWhereTheSchedulerIsOff() {
    runner.run(context -> assertThat(context).doesNotHaveBean(ServiceBusQueueProbe.class));
  }
}
