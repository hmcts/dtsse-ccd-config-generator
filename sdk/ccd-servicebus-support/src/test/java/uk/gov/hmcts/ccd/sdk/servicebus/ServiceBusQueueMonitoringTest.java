package uk.gov.hmcts.ccd.sdk.servicebus;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import uk.gov.hmcts.ccd.sdk.monitoring.ServiceBusQueueProbe;

class ServiceBusQueueMonitoringTest {

  @Test
  void monitorsTheQueueEvenWhereThisInstanceDoesNotPublish() {
    new ApplicationContextRunner()
        .withUserConfiguration(ServiceBusQueueMonitoring.class)
        .run(context -> assertThat(context).hasSingleBean(ServiceBusQueueProbe.class));
  }
}
