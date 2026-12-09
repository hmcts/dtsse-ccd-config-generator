package uk.gov.hmcts.ccd.sdk;

import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import uk.gov.hmcts.ccd.sdk.monitoring.ElasticsearchQueueProbe;

// Monitors the indexing queue on instances that run the indexer, under the same condition.
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(name = "uk.gov.hmcts.ccd.sdk.monitoring.ElasticsearchQueueProbe")
@ConditionalOnProperty(
    name = "ccd.sdk.decentralised.es-indexer.enabled",
    havingValue = "true",
    matchIfMissing = true)
class ElasticsearchQueueMonitoring {

  @Bean
  ElasticsearchQueueProbe elasticsearchQueueProbe() {
    return new ElasticsearchQueueProbe();
  }
}
