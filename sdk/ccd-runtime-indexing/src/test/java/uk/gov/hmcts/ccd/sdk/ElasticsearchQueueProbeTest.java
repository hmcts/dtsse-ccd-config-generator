package uk.gov.hmcts.ccd.sdk;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import uk.gov.hmcts.ccd.sdk.config.DecentralisedFlywayAutoConfiguration;
import uk.gov.hmcts.ccd.sdk.monitoring.QueueStatus;

@SpringBootTest(classes = ElasticsearchQueueProbeTest.TestConfig.class, properties = {
    "spring.datasource.url=jdbc:tc:postgresql:15-alpine:///es-queue-probe",
    "spring.datasource.driver-class-name=org.testcontainers.jdbc.ContainerDatabaseDriver"
})
class ElasticsearchQueueProbeTest {

  private static final long REFERENCE = 1000000000000001L;

  private final ElasticsearchQueueProbe probe = new ElasticsearchQueueProbe();

  @Autowired
  private JdbcTemplate jdbc;

  @BeforeEach
  void setUp() {
    jdbc.execute("truncate table ccd.case_data cascade");
    jdbc.update("""
        insert into ccd.case_data (id, reference, version, jurisdiction, case_type_id, state, data,
          supplementary_data, security_classification, case_revision, last_modified, last_state_modified_date)
        values (1, ?, 1, 'TEST', 'TestCase', 'Submitted', '{}', '{}', 'PUBLIC', 1, now(), now())
        """, REFERENCE);
    // Creating the case queues it for indexing.
    jdbc.update("delete from ccd.es_queue");
  }

  @Test
  void reportsCasesWaitingToBeIndexed() {
    jdbc.update("insert into ccd.es_queue (reference, case_revision, enqueued_at)"
        + " values (?, 1, now() - interval '10 minutes')", REFERENCE);

    QueueStatus status = probe.measure(jdbc);

    assertThat(status.waiting()).isEqualTo(1);
    assertThat(status.oldestDue()).isBetween(Duration.ofMinutes(10), Duration.ofMinutes(11));
  }

  @Test
  void bulkReindexingIsNotDueUntilItsTime() {
    jdbc.update("insert into ccd.es_queue (reference, case_revision, enqueued_at)"
        + " values (?, 1, now() + interval '10 minutes')", REFERENCE);

    assertThat(probe.measure(jdbc)).isEqualTo(new QueueStatus(1, Duration.ZERO, 0));
  }

  @Test
  void reportsCasesElasticsearchRejectedAsFailed() {
    jdbc.update("""
        insert into ccd.case_event (id, case_data_id, case_type_version, event_id, user_id, case_type_id, state_id,
          data, user_first_name, user_last_name, event_name, state_name, security_classification, version,
          case_revision, idempotency_key)
        values (1, 1, 1, 'event', 'user', 'TestCase', 'Submitted', '{}', 'A', 'User', 'Event', 'Submitted',
          'PUBLIC', 1, 1, gen_random_uuid())
        """);
    jdbc.update("insert into ccd.es_dead_letter_queue (case_event_id, case_revision, index_id)"
        + " values (1, 1, 'testcase_cases')");

    assertThat(probe.measure(jdbc)).isEqualTo(new QueueStatus(0, Duration.ZERO, 1));
  }

  @Test
  void isOnlyRegisteredWhereTheIndexerRuns() {
    ApplicationContextRunner runner = new ApplicationContextRunner()
        .withUserConfiguration(ElasticsearchQueueProbe.class);

    runner.run(context -> assertThat(context).hasSingleBean(ElasticsearchQueueProbe.class));
    runner.withPropertyValues("ccd.sdk.decentralised.es-indexer.enabled=false")
        .run(context -> assertThat(context).doesNotHaveBean(ElasticsearchQueueProbe.class));
  }

  @Configuration
  @ImportAutoConfiguration({
      DecentralisedFlywayAutoConfiguration.class,
      DataSourceAutoConfiguration.class,
      JdbcTemplateAutoConfiguration.class,
      FlywayAutoConfiguration.class
  })
  static class TestConfig {
  }
}
