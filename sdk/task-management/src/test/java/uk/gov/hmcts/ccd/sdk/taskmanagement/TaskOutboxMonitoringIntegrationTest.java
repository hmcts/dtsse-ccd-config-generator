package uk.gov.hmcts.ccd.sdk.taskmanagement;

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
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import uk.gov.hmcts.ccd.sdk.config.DecentralisedFlywayAutoConfiguration;
import uk.gov.hmcts.ccd.sdk.monitoring.QueueStatus;
import uk.gov.hmcts.ccd.sdk.monitoring.TaskOutboxQueueProbe;

/** How the outbox's own writes look to the queue monitor. */
@SpringBootTest(classes = TaskOutboxMonitoringIntegrationTest.TestConfig.class, properties = {
    "spring.datasource.url=jdbc:tc:postgresql:15-alpine:///task-outbox-monitoring",
    "spring.datasource.driver-class-name=org.testcontainers.jdbc.ContainerDatabaseDriver"
})
class TaskOutboxMonitoringIntegrationTest {

  private static final String CASE = "1000000000000001";

  @Autowired
  private JdbcTemplate jdbc;

  @Autowired
  private NamedParameterJdbcTemplate namedJdbc;

  private TaskOutboxRepository repository;

  @BeforeEach
  void setUp() {
    repository = new TaskOutboxRepository(namedJdbc, new TaskManagementProperties());
    jdbc.update("delete from ccd.task_outbox");
    jdbc.update("""
        insert into ccd.case_data (id, reference, version, jurisdiction, case_type_id, state, data,
          supplementary_data, security_classification, case_revision, last_modified, last_state_modified_date)
        values (1, ?, 1, 'TEST', 'TestCase', 'Submitted', '{}', '{}', 'PUBLIC', 1, now(), now())
        on conflict (reference) do nothing
        """, Long.parseLong(CASE));
  }

  @Test
  void aTaskReclaimedAfterUnfinishedProcessingKeepsAgingFromWhenItWasDue() {
    repository.enqueue(CASE, "{}", "initiate");
    long id = jdbc.queryForObject("select id from ccd.task_outbox", Long.class);
    jdbc.update("update ccd.task_outbox set created = localtimestamp - interval '20 minutes' where id = ?", id);

    // Processing never finishes, so each time the lease runs out the task is claimed again.
    for (int claim = 0; claim < 3; claim++) {
      assertThat(repository.markProcessing(id)).isTrue();
      jdbc.update("update ccd.task_outbox set next_attempt_at = localtimestamp - interval '1 second' where id = ?",
          id);
    }

    QueueStatus status = new TaskOutboxQueueProbe().measure(jdbc);

    assertThat(status.waiting()).isEqualTo(1);
    assertThat(status.oldestDue()).isGreaterThanOrEqualTo(Duration.ofMinutes(20));
  }

  @Test
  void aDelayedTaskIsAgedFromWhenItWasDueNotWhenItWasQueued() {
    jdbc.update("""
        insert into ccd.task_outbox (case_id, payload, requested_action, created, next_attempt_at)
        values (?, '{}', 'initiate', localtimestamp - interval '3 days', localtimestamp - interval '2 minutes')
        """, Long.parseLong(CASE));
    long id = jdbc.queryForObject("select id from ccd.task_outbox", Long.class);

    assertThat(repository.markProcessing(id)).isTrue();
    QueueStatus status = new TaskOutboxQueueProbe().measure(jdbc);

    assertThat(status.oldestDue()).isBetween(Duration.ofMinutes(2), Duration.ofMinutes(3));
  }

  @Test
  void aTaskFailingSinceBeforeTheUpgradeKeepsAgingFromItsFirstFailure() {
    jdbc.update("""
        insert into ccd.task_outbox (case_id, payload, requested_action, status, created, next_attempt_at)
        values (?, '{}', 'initiate', 'FAILED', localtimestamp - interval '3 days', localtimestamp - interval '1 second')
        """, Long.parseLong(CASE));
    long id = jdbc.queryForObject("select id from ccd.task_outbox", Long.class);
    jdbc.update("insert into ccd.task_outbox_history (task_outbox_id, status, created)"
        + " values (?, 'FAILED', localtimestamp - interval '40 minutes')", id);

    assertThat(repository.markProcessing(id)).isTrue();
    QueueStatus status = new TaskOutboxQueueProbe().measure(jdbc);

    assertThat(status.oldestDue()).isBetween(Duration.ofMinutes(40), Duration.ofMinutes(41));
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
