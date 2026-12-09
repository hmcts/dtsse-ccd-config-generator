package uk.gov.hmcts.ccd.sdk.servicebus;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.TimeZone;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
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

@SpringBootTest(classes = ServiceBusQueueProbeTest.TestConfig.class, properties = {
    "spring.datasource.url=jdbc:tc:postgresql:15-alpine:///service-bus-probe",
    "spring.datasource.driver-class-name=org.testcontainers.jdbc.ContainerDatabaseDriver"
})
class ServiceBusQueueProbeTest {

  private static final long REFERENCE = 1000000000000001L;
  private static final TimeZone ORIGINAL_TIME_ZONE = TimeZone.getDefault();

  private final ServiceBusQueueProbe probe = new ServiceBusQueueProbe();

  @Autowired
  private JdbcTemplate jdbc;

  // Offset from UTC, as the queue stores times in UTC whatever the service's zone.
  @BeforeAll
  static void useTimeZoneOffsetFromUtc() {
    TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"));
  }

  @AfterAll
  static void restoreTimeZone() {
    TimeZone.setDefault(ORIGINAL_TIME_ZONE);
  }

  @BeforeEach
  void setUp() {
    jdbc.execute("truncate table ccd.case_data cascade");
    jdbc.update("delete from ccd.message_queue_candidates");
    jdbc.update("""
        insert into ccd.case_data (id, reference, version, jurisdiction, case_type_id, state, data,
          supplementary_data, security_classification, case_revision, last_modified, last_state_modified_date)
        values (1, ?, 1, 'TEST', 'TestCase', 'Submitted', '{}', '{}', 'PUBLIC', 1, now(), now())
        """, REFERENCE);
  }

  @Test
  void reportsOnlyUnpublishedMessages() {
    insertMessage("30 minutes", null);
    insertMessage("10 minutes", null);
    insertMessage("2 days", "now()");

    QueueStatus status = probe.measure(jdbc);

    assertThat(status.waiting()).isEqualTo(2);
    assertThat(status.oldestDue()).isBetween(Duration.ofMinutes(30), Duration.ofMinutes(31));
    assertThat(status.failed()).isZero();
  }

  @Test
  void isOnlyRegisteredWhereTheSchedulerRuns() {
    ApplicationContextRunner runner = new ApplicationContextRunner()
        .withUserConfiguration(ServiceBusQueueProbe.class);

    runner.withPropertyValues("spring.jms.servicebus.enabled=true", "ccd.servicebus.scheduler-enabled=true")
        .run(context -> assertThat(context).hasSingleBean(ServiceBusQueueProbe.class));
    runner.withPropertyValues("spring.jms.servicebus.enabled=true")
        .run(context -> assertThat(context).doesNotHaveBean(ServiceBusQueueProbe.class));
  }

  private void insertMessage(String ago, String published) {
    jdbc.update("""
        insert into ccd.message_queue_candidates (reference, message_type, time_stamp, published, message_information)
        values (?, 'CASE_EVENT', (now() at time zone 'UTC') - ?::interval, %s, '{}')
        """.formatted(published), REFERENCE, ago);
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
