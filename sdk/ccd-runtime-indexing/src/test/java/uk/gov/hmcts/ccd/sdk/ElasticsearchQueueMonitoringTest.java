package uk.gov.hmcts.ccd.sdk;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import uk.gov.hmcts.ccd.sdk.monitoring.ElasticsearchQueueProbe;

class ElasticsearchQueueMonitoringTest {

  private final ApplicationContextRunner runner = new ApplicationContextRunner()
      .withUserConfiguration(ElasticsearchQueueMonitoring.class);

  @Test
  void monitorsTheQueueWhereTheIndexerRuns() {
    runner.run(context -> assertThat(context).hasSingleBean(ElasticsearchQueueProbe.class));
  }

  @Test
  void doesNotMonitorTheQueueWhereTheIndexerIsOff() {
    runner.withPropertyValues("ccd.sdk.decentralised.es-indexer.enabled=false")
        .run(context -> assertThat(context).doesNotHaveBean(ElasticsearchQueueProbe.class));
  }
}
