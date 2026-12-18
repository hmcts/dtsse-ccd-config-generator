package uk.gov.hmcts.ccd.sdk.monitoring;

import java.time.Duration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A queue's state.
 *
 * @param waiting items waiting, including any not yet due
 * @param oldestDue how long the longest-due waiting item has been due, or zero if none is due
 * @param failed items given up on that need someone to look at them
 */
public record QueueStatus(long waiting, Duration oldestDue, long failed) {

  /**
   * Runs a query returning one row with the columns {@code waiting}, {@code oldest_due_seconds} (null or negative when
   * nothing is due) and {@code failed}.
   */
  public static QueueStatus query(JdbcTemplate jdbc, String sql) {
    return jdbc.queryForObject(sql, (rs, rowNum) -> new QueueStatus(
        rs.getLong("waiting"),
        Duration.ofSeconds(Math.max(0, rs.getLong("oldest_due_seconds"))),
        rs.getLong("failed")));
  }
}
