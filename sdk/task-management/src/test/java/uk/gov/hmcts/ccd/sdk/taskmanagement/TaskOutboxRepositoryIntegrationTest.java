package uk.gov.hmcts.ccd.sdk.taskmanagement;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import uk.gov.hmcts.ccd.sdk.config.DecentralisedFlywayAutoConfiguration;
import uk.gov.hmcts.ccd.sdk.taskmanagement.model.outbox.TaskOutboxRecord;

/**
 * Runs the outbox claim against the SDK's real schema, as every replica of a service does on each poll.
 */
@Testcontainers
class TaskOutboxRepositoryIntegrationTest {

  @Container
  private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  private static final long CASE_REFERENCE = 1234567890123456L;

  private static DataSource dataSource;
  private static JdbcTemplate jdbc;
  private static TaskOutboxRepository repository;

  @BeforeAll
  static void migrate() {
    dataSource = new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(
            DecentralisedFlywayAutoConfiguration.class, FlywayAutoConfiguration.class))
        .withBean(DataSource.class, () -> dataSource)
        .run(context -> assertThat(context).hasNotFailed());
    jdbc = new JdbcTemplate(dataSource);
    repository = new TaskOutboxRepository(new NamedParameterJdbcTemplate(dataSource), new TaskManagementProperties());
  }

  @BeforeEach
  void seedCase() {
    jdbc.update("delete from ccd.case_data");
    jdbc.update("""
        insert into ccd.case_data (id, reference, security_classification, jurisdiction, case_type_id, state, data)
        values (1, ?, 'PUBLIC', 'TEST', 'TestCase', 'Open', '{}'::jsonb)
        """, CASE_REFERENCE);
  }

  @Test
  void claimsDueRecordsOldestFirstAndMarksThemProcessing() {
    List<Long> ids = enqueue(3);

    List<TaskOutboxRecord> claimed = repository.claimPending(5, 0);

    assertThat(claimed).extracting(TaskOutboxRecord::id).containsExactlyElementsOf(ids);
    assertThat(jdbc.queryForList("select status::text from ccd.task_outbox", String.class))
        .containsOnly("PROCESSING");
  }

  @Test
  void doesNotClaimARecordAgainUntilItsProcessingTimeoutHasPassed() {
    long id = enqueue(1).getFirst();
    repository.claimPending(5, 0);

    assertThat(repository.claimPending(5, 0)).isEmpty();

    jdbc.update("update ccd.task_outbox set next_attempt_at = now() - interval '1 second' where id = ?", id);
    assertThat(repository.claimPending(5, 0)).extracting(TaskOutboxRecord::id).containsExactly(id);
  }

  @Test
  void skipsRecordsNotYetDueOrOutOfAttempts() {
    long due = enqueue(1).getFirst();
    long later = enqueue(1).getFirst();
    long exhausted = enqueue(1).getFirst();
    jdbc.update("update ccd.task_outbox set next_attempt_at = ? where id = ?",
        LocalDateTime.now().plusHours(1), later);
    jdbc.update("update ccd.task_outbox set status = 'FAILED', attempt_count = 3 where id = ?", exhausted);

    assertThat(repository.claimPending(5, 3)).extracting(TaskOutboxRecord::id).containsExactly(due);
  }

  @Test
  void secondPollerClaimsTheNextBatchWhileTheFirstClaimIsStillInProgress() throws Exception {
    List<Long> ids = enqueue(10);
    TransactionTemplate transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));

    List<Long> second = transaction.execute(status -> {
      // The first poller's claim holds its row locks until this transaction commits.
      assertThat(repository.claimPending(5, 0)).extracting(TaskOutboxRecord::id)
          .containsExactlyElementsOf(ids.subList(0, 5));
      try {
        return CompletableFuture.supplyAsync(() -> repository.claimPending(5, 0))
            .get(10, TimeUnit.SECONDS)
            .stream().map(TaskOutboxRecord::id).toList();
      } catch (Exception e) {
        throw new AssertionError("The second poller waited for the first poller's claim", e);
      }
    });

    assertThat(second).containsExactlyElementsOf(ids.subList(5, 10));
  }

  @Test
  void renewingAHeldClaimRestartsItsProcessingTimeout() throws Exception {
    long id = enqueue(1).getFirst();
    TaskOutboxRecord claimed = repository.claimPending(5, 0).getFirst();
    assertThat(claimed.claimedUntil()).isEqualTo(leaseOf(id));
    Thread.sleep(5);

    assertThat(repository.renewClaim(claimed)).isTrue();

    assertThat(leaseOf(id)).isAfter(claimed.claimedUntil());
    assertThat(repository.claimPending(5, 0)).isEmpty();
  }

  @Test
  void aClaimTakenOverByAnotherPollerCannotBeRenewed() throws Exception {
    // Claims made through this repository time out almost at once, as a slow batch's later records would.
    TaskOutboxRepository shortLeases = repositoryWithProcessingTimeout(Duration.ofMillis(1));
    List<Long> ids = enqueue(2);
    List<TaskOutboxRecord> firstBatch = shortLeases.claimPending(5, 0);
    Thread.sleep(5);
    // The first poller renews the record it sends first; the second record is still waiting its turn.
    assertThat(repository.renewClaim(firstBatch.get(0))).isTrue();
    List<TaskOutboxRecord> secondBatch = repository.claimPending(5, 0);
    assertThat(secondBatch).extracting(TaskOutboxRecord::id).containsExactly(ids.get(1));

    assertThat(repository.renewClaim(firstBatch.get(1))).isFalse();
    assertThat(repository.renewClaim(secondBatch.getFirst())).isTrue();
  }

  @Test
  void aProcessedRecordCannotBeRenewed() {
    enqueue(1);
    TaskOutboxRecord claimed = repository.claimPending(5, 0).getFirst();
    repository.markProcessed(claimed.id(), 201);

    assertThat(repository.renewClaim(claimed)).isFalse();
  }

  private LocalDateTime leaseOf(long id) {
    return jdbc.queryForObject("select next_attempt_at from ccd.task_outbox where id = ?", LocalDateTime.class, id);
  }

  private static TaskOutboxRepository repositoryWithProcessingTimeout(Duration timeout) {
    TaskManagementProperties properties = new TaskManagementProperties();
    properties.getOutbox().getPoller().setProcessingTimeout(timeout);
    return new TaskOutboxRepository(new NamedParameterJdbcTemplate(dataSource), properties);
  }

  private List<Long> enqueue(int count) {
    for (int i = 0; i < count; i++) {
      repository.enqueue(Long.toString(CASE_REFERENCE), "{}", "initiate");
    }
    return jdbc.queryForList("select id from ccd.task_outbox order by id desc limit ?", Long.class, count)
        .reversed();
  }
}
