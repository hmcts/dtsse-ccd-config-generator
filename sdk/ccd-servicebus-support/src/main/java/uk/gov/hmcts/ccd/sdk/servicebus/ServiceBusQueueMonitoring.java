package uk.gov.hmcts.ccd.sdk.servicebus;

import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import uk.gov.hmcts.ccd.sdk.monitoring.ServiceBusQueueProbe;

// Monitors the outbox wherever this module is, whether or not this instance runs the scheduler, so every instance of
// the service checks the same queues. Without messaging configured nothing is queued, so the queue reports as empty.
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(name = "uk.gov.hmcts.ccd.sdk.monitoring.ServiceBusQueueProbe")
class ServiceBusQueueMonitoring {

  @Bean
  ServiceBusQueueProbe serviceBusQueueProbe() {
    return new ServiceBusQueueProbe();
  }
}
