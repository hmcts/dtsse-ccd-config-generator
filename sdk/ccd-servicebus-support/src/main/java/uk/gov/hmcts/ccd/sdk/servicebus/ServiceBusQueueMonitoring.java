package uk.gov.hmcts.ccd.sdk.servicebus;

import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import uk.gov.hmcts.ccd.sdk.monitoring.ServiceBusQueueProbe;

// Monitors the outbox on instances that run CcdCaseEventScheduler, under the same condition.
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(name = "uk.gov.hmcts.ccd.sdk.monitoring.ServiceBusQueueProbe")
@ConditionalOnProperty(
    name = {"spring.jms.servicebus.enabled", "ccd.servicebus.scheduler-enabled"},
    havingValue = "true"
)
class ServiceBusQueueMonitoring {

  @Bean
  ServiceBusQueueProbe serviceBusQueueProbe() {
    return new ServiceBusQueueProbe();
  }
}
