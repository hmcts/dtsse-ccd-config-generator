package uk.gov.hmcts.ccd.sdk.taskmanagement;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import uk.gov.hmcts.ccd.sdk.taskmanagement.model.outbox.TaskOutboxRecord;
import uk.gov.hmcts.ccd.sdk.taskmanagement.model.outbox.TaskOutboxStatus;

public class TaskOutboxRepository {
  private final NamedParameterJdbcTemplate jdbc;
  private final Duration processingTimeout;

  public TaskOutboxRepository(NamedParameterJdbcTemplate jdbc, TaskManagementProperties properties) {
    this.jdbc = jdbc;
    this.processingTimeout = properties.getOutbox().getPoller().getProcessingTimeout();
  }

  public void enqueue(String caseId, String payload, String action) {
    enqueue(caseId, payload, action, null);
  }

  public void enqueue(String caseId, String payload, String action, LocalDateTime nextAttemptAt) {
    MapSqlParameterSource params = new MapSqlParameterSource()
        .addValue("action", action)
        .addValue("caseId", parseCaseId(caseId))
        .addValue("payload", payload)
        .addValue("nextAttemptAt", nextAttemptAt);

    jdbc.update(
        """
            insert into ccd.task_outbox (case_id, payload, requested_action, next_attempt_at)
            values (:caseId, :payload::jsonb, :action::ccd.task_action, :nextAttemptAt)
            """,
        params
    );
  }

  private long parseCaseId(String caseId) {
    try {
      return Long.parseLong(caseId);
    } catch (NumberFormatException ex) {
      throw new IllegalArgumentException("caseId must be a numeric CCD case reference", ex);
    }
  }

  /**
   * Claims up to {@code limit} due records, oldest first, and marks them {@code PROCESSING} until the processing
   * timeout. The claim is one statement: rows another poller is claiming at the same moment are skipped rather
   * than waited for, so concurrent pollers on other replicas each get a different batch. A claimed record that
   * is neither processed nor failed within the timeout becomes due again.
   *
   * <p>The whole batch shares one lease, but the poller sends its records one at a time, so it calls
   * {@link #renewClaim} before each one.
   */
  public List<TaskOutboxRecord> claimPending(int limit, int maxAttempts) {
    LocalDateTime now = LocalDateTime.now();
    // The status filter compares the enum with literals (not status::text) so a partial index on unprocessed
    // rows can serve it.
    List<TaskOutboxRecord> claimed = jdbc.query(
        """
            with due as (
              select id
              from ccd.task_outbox
              where status in ('NEW', 'FAILED', 'PROCESSING')
               and (next_attempt_at is null or next_attempt_at <= :now)
               and (:maxAttempts = 0 or attempt_count < :maxAttempts)
              order by id
              limit :limit
              for update skip locked
            )
            update ccd.task_outbox t
            set status = 'PROCESSING', updated = :now, next_attempt_at = :processingUntil
            from due
            where t.id = due.id
            returning t.id, t.payload::text as payload, t.requested_action, t.attempt_count, t.next_attempt_at
            """,
        Map.of(
            "now", now,
            "processingUntil", now.plus(processingTimeout),
            "limit", limit,
            "maxAttempts", maxAttempts
        ),
        (rs, rowNum) -> new TaskOutboxRecord(
            rs.getLong("id"),
            rs.getString("payload"),
            rs.getString("requested_action"),
            rs.getInt("attempt_count"),
            // Read back as stored, so renewClaim compares it with exactly the value in the row.
            rs.getObject("next_attempt_at", LocalDateTime.class)
        )
    );
    // update ... returning does not keep the order of the claimed rows.
    return claimed.stream()
        .sorted(Comparator.comparingLong(TaskOutboxRecord::id))
        .toList();
  }

  /**
   * Restarts a claimed record's processing timeout from now, just before the poller sends it. Returns
   * {@code false}, and changes nothing, if the record no longer carries the lease it was claimed with: its
   * claim timed out while earlier records in the batch were sent, and another poller has claimed it since. The
   * caller must then skip the record, or Task Management would receive it twice.
   */
  public boolean renewClaim(TaskOutboxRecord record) {
    LocalDateTime now = LocalDateTime.now();
    int updated = jdbc.update(
        """
            update ccd.task_outbox
            set next_attempt_at = :processingUntil, updated = :now
            where id = :id
              and status = 'PROCESSING'
              and next_attempt_at = :claimedUntil
            """,
        new MapSqlParameterSource()
            .addValue("id", record.id())
            .addValue("now", now)
            .addValue("processingUntil", now.plus(processingTimeout))
            .addValue("claimedUntil", record.claimedUntil())
    );
    return updated == 1;
  }

  @Transactional
  public void markProcessed(long id, int statusCode) {
    LocalDateTime now = LocalDateTime.now();
    MapSqlParameterSource params = new MapSqlParameterSource()
        .addValue("id", id)
        .addValue("status", TaskOutboxStatus.PROCESSED.name())
        .addValue("updated", now)
        .addValue("nextAttemptAt", null);

    jdbc.update(
        """
            update ccd.task_outbox
            set status = cast(:status as ccd.task_outbox_status),
              updated = :updated,
              next_attempt_at = :nextAttemptAt
            where id = :id
            """,
        params
    );

    recordHistory(id, TaskOutboxStatus.PROCESSED, statusCode, null, now);
  }

  @Transactional
  public void markFailed(long id, Integer statusCode, String error, LocalDateTime nextAttemptAt) {
    LocalDateTime now = LocalDateTime.now();
    MapSqlParameterSource params = new MapSqlParameterSource()
        .addValue("id", id)
        .addValue("status", TaskOutboxStatus.FAILED.name())
        .addValue("updated", now)
        .addValue("nextAttemptAt", nextAttemptAt);

    jdbc.update(
        """
            update ccd.task_outbox
            set status = cast(:status as ccd.task_outbox_status),
              updated = :updated,
              attempt_count = attempt_count + 1,
              next_attempt_at = :nextAttemptAt
            where id = :id
            """,
        params
    );

    recordHistory(id, TaskOutboxStatus.FAILED, statusCode, error, now);
  }

  private void recordHistory(
      long id,
      TaskOutboxStatus status,
      Integer statusCode,
      String error,
      LocalDateTime created
  ) {
    MapSqlParameterSource params = new MapSqlParameterSource()
        .addValue("taskOutboxId", id)
        .addValue("status", status.name())
        .addValue("statusCode", statusCode)
        .addValue("error", error)
        .addValue("created", created);

    jdbc.update(
        """
            insert into ccd.task_outbox_history (task_outbox_id, status, response_code, error, created)
            values (:taskOutboxId, cast(:status as ccd.task_outbox_status), :statusCode, :error, :created)
            """,
        params
    );
  }
}
