package uk.gov.hmcts.ccd.sdk.monitoring;

import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnSingleCandidate;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.context.annotation.Bean;

@AutoConfiguration(after = DataSourceAutoConfiguration.class)
@ConditionalOnSingleCandidate(DataSource.class)
@ConditionalOnProperty(name = "ccd.sdk.queue-monitor.enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(QueueMonitorProperties.class)
public class QueueMonitorAutoConfiguration {

  @Bean
  QueueMonitor ccdQueueMonitor(DataSource dataSource, QueueMonitorProperties properties,
                               ObjectProvider<QueueProbe> probes) {
    return new QueueMonitor(dataSource, properties, probes.orderedStream().filter(properties::enabled).toList());
  }
}
