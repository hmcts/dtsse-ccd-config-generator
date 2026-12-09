package uk.gov.hmcts.ccd.sdk.monitoring;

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

/** The probes for the queues whose tables this module owns, against its migrations. */
@SpringBootTest(classes = RuntimeQueueProbesIntegrationTest.TestConfig.class, properties = {
    "spring.datasource.url=jdbc:tc:postgresql:15-alpine:///queue-probes",
    "spring.datasource.driver-class-name=org.testcontainers.jdbc.ContainerDatabaseDriver"
})
class RuntimeQueueProbesIntegrationTest {

  private static final long REFERENCE = 1000000000000001L;
  private static final TimeZone ORIGINAL_TIME_ZONE = TimeZone.getDefault();

  @Autowired
  private JdbcTemplate jdbc;

  // Offset from UTC, as the queues do not all store times in the same zone.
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

    QueueStatus status = new ElasticsearchQueueProbe().measure(jdbc);

    assertThat(status.waiting()).isEqualTo(1);
    assertThat(status.oldestDue()).isBetween(Duration.ofMinutes(10), Duration.ofMinutes(11));
  }

  @Test
  void bulkReindexingIsNotDueUntilItsTime() {
    jdbc.update("insert into ccd.es_queue (reference, case_revision, enqueued_at)"
        + " values (?, 1, now() + interval '10 minutes')", REFERENCE);

    assertThat(new ElasticsearchQueueProbe().measure(jdbc)).isEqualTo(new QueueStatus(1, Duration.ZERO, 0));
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

    assertThat(new ElasticsearchQueueProbe().measure(jdbc)).isEqualTo(new QueueStatus(0, Duration.ZERO, 1));
  }

  @Test
  void reportsOnlyUnpublishedServiceBusMessages() {
    insertMessage("30 minutes", null);
    insertMessage("10 minutes", null);
    insertMessage("2 days", "now()");

    QueueStatus status = new ServiceBusQueueProbe().measure(jdbc);

    assertThat(status.waiting()).isEqualTo(2);
    assertThat(status.oldestDue()).isBetween(Duration.ofMinutes(30), Duration.ofMinutes(31));
    assertThat(status.failed()).isZero();
  }

  @Test
  void reportsTasksNotYetSentButNotDelayedOrSentOnes() {
    insertTask("NEW", "20 minutes", "null");
    insertTask("NEW", "3 days", "localtimestamp + interval '1 day'");
    insertTask("PROCESSED", "3 days", "null");

    QueueStatus status = new TaskOutboxQueueProbe().measure(jdbc);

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

    QueueStatus status = new TaskOutboxQueueProbe().measure(jdbc);

    assertThat(status.waiting()).isEqualTo(1);
    assertThat(status.oldestDue()).isBetween(Duration.ofMinutes(40), Duration.ofMinutes(41));
  }

  @Test
  void agesAClaimedTaskFromWhenItFirstBecameDue() {
    long id = insertTask("PROCESSING", "3 days", "localtimestamp + interval '5 minutes'");
    jdbc.update("update ccd.task_outbox set first_due_at = localtimestamp - interval '30 minutes',"
        + " updated = localtimestamp - interval '1 minute' where id = ?", id);

    QueueStatus status = new TaskOutboxQueueProbe().measure(jdbc);

    assertThat(status.waiting()).isEqualTo(1);
    assertThat(status.oldestDue()).isBetween(Duration.ofMinutes(30), Duration.ofMinutes(31));
  }

  @Test
  void reportsTasksOutOfRetriesAsFailed() {
    insertTask("FAILED", "3 days", "null");

    assertThat(new TaskOutboxQueueProbe().measure(jdbc)).isEqualTo(new QueueStatus(0, Duration.ZERO, 1));
  }

  private void insertMessage(String ago, String published) {
    jdbc.update("""
        insert into ccd.message_queue_candidates (reference, message_type, time_stamp, published, message_information)
        values (?, 'CASE_EVENT', (now() at time zone 'UTC') - ?::interval, %s, '{}')
        """.formatted(published), REFERENCE, ago);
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
