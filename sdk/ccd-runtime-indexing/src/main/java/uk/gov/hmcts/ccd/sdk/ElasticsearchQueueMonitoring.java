package uk.gov.hmcts.ccd.sdk;

import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import uk.gov.hmcts.ccd.sdk.monitoring.ElasticsearchQueueProbe;

// Monitors the indexing queue wherever this module is, whether or not this instance runs the indexer, so every instance
// of the service checks the same queues.
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(name = "uk.gov.hmcts.ccd.sdk.monitoring.ElasticsearchQueueProbe")
class ElasticsearchQueueMonitoring {

  @Bean
  ElasticsearchQueueProbe elasticsearchQueueProbe() {
    return new ElasticsearchQueueProbe();
  }
}
