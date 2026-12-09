package uk.gov.hmcts.ccd.sdk.taskmanagement;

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
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import uk.gov.hmcts.ccd.sdk.config.DecentralisedFlywayAutoConfiguration;
import uk.gov.hmcts.ccd.sdk.monitoring.QueueStatus;

@SpringBootTest(classes = TaskOutboxQueueProbeTest.TestConfig.class, properties = {
    "spring.datasource.url=jdbc:tc:postgresql:15-alpine:///task-outbox-probe",
    "spring.datasource.driver-class-name=org.testcontainers.jdbc.ContainerDatabaseDriver"
})
class TaskOutboxQueueProbeTest {

  private static final long REFERENCE = 1000000000000001L;
  private static final TimeZone ORIGINAL_TIME_ZONE = TimeZone.getDefault();

  private final TaskOutboxQueueProbe probe = new TaskOutboxQueueProbe();

  @Autowired
  private JdbcTemplate jdbc;

  // Offset from UTC, as the outbox stores times in the session's zone.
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
    jdbc.update("delete from ccd.task_outbox_history");
    jdbc.update("delete from ccd.task_outbox");
    jdbc.update("""
        insert into ccd.case_data (id, reference, version, jurisdiction, case_type_id, state, data,
          supplementary_data, security_classification, case_revision, last_modified, last_state_modified_date)
        values (1, ?, 1, 'TEST', 'TestCase', 'Submitted', '{}', '{}', 'PUBLIC', 1, now(), now())
        on conflict (reference) do nothing
        """, REFERENCE);
  }

  @Test
  void reportsTasksNotYetSentButNotDelayedOrSentOnes() {
    insertTask("NEW", "20 minutes", "null");
    insertTask("NEW", "3 days", "localtimestamp + interval '1 day'");
    insertTask("PROCESSED", "3 days", "null");

    QueueStatus status = probe.measure(jdbc);

    assertThat(status.waiting()).isEqualTo(2);
    assertThat(status.oldestDue()).isBetween(Duration.ofMinutes(20), Duration.ofMinutes(21));
    assertThat(status.failed()).isZero();
  }

  @Test
  void agesARetriedTaskFromItsFirstFailure() {
    long id = insertTask("FAILED", "3 days", "localtimestamp + interval '5 minutes'");
    for (String ago : new String[] {"40 minutes", "1 minute"}) {
      jdbc.update("insert into ccd.task_outbox_history (task_outbox_id, status, created)"
          + " values (?, 'FAILED', localtimestamp - ?::interval)", id, ago);
    }

    QueueStatus status = probe.measure(jdbc);

    assertThat(status.waiting()).isEqualTo(1);
    assertThat(status.oldestDue()).isBetween(Duration.ofMinutes(40), Duration.ofMinutes(41));
  }

  @Test
  void reportsTasksOutOfRetriesAsFailed() {
    insertTask("FAILED", "3 days", "null");

    assertThat(probe.measure(jdbc)).isEqualTo(new QueueStatus(0, Duration.ZERO, 1));
  }

  private long insertTask(String status, String createdAgo, String nextAttemptAt) {
    return jdbc.queryForObject("""
        insert into ccd.task_outbox (case_id, payload, requested_action, status, created, next_attempt_at)
        values (?, '{}', 'initiate', ?::ccd.task_outbox_status, localtimestamp - ?::interval, %s)
        returning id
        """.formatted(nextAttemptAt), Long.class, REFERENCE, status, createdAgo);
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
