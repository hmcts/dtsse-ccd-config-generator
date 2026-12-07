package uk.gov.hmcts.ccd.sdk.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PostgresAdvisoryLockTest {

  private DataSource dataSource;
  private Connection connection;
  private PreparedStatement statement;
  private ResultSet resultSet;
  private PostgresAdvisoryLock lock;

  @BeforeEach
  void setUp() throws Exception {
    dataSource = mock(DataSource.class);
    connection = mock(Connection.class);
    statement = mock(PreparedStatement.class);
    resultSet = mock(ResultSet.class);
    when(dataSource.getConnection()).thenReturn(connection);
    when(connection.prepareStatement(anyString())).thenReturn(statement);
    when(statement.executeQuery()).thenReturn(resultSet);
    lock = new PostgresAdvisoryLock(dataSource);
  }

  @Test
  void runsWhenLockAcquiredAndReleases() throws Exception {
    when(resultSet.next()).thenReturn(true);
    when(resultSet.getBoolean(1)).thenReturn(true);

    AtomicBoolean ran = new AtomicBoolean();
    assertThat(lock.runIfAcquired("ns", "name", () -> ran.set(true))).isTrue();
    assertThat(ran).isTrue();
    verify(connection).close();
  }

  @Test
  void skipsWhenLockNotAcquired() throws Exception {
    when(resultSet.next()).thenReturn(true);
    when(resultSet.getBoolean(1)).thenReturn(false);

    Runnable shouldNotRun = () -> {
      throw new IllegalStateException("should not run");
    };
    assertThat(lock.runIfAcquired("ns", "name", shouldNotRun)).isFalse();
    verify(connection).close();
  }

  @Test
  void wrapsSqlFailures() throws Exception {
    when(dataSource.getConnection()).thenThrow(new SQLException("down"));
    assertThatThrownBy(() -> lock.runIfAcquired("ns", "name", () -> "x"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Could not use PostgreSQL advisory lock");
  }

  @Test
  void abortsWhenUnlockFails() throws Exception {
    when(resultSet.next()).thenReturn(true, true);
    when(resultSet.getBoolean(1)).thenReturn(true, false);

    assertThat(lock.runIfAcquired("ns", "name", () -> "ok")).contains("ok");
    verify(connection).abort(org.mockito.ArgumentMatchers.any());
  }

  @Test
  void rejectsNullOperationResult() throws Exception {
    when(resultSet.next()).thenReturn(true);
    when(resultSet.getBoolean(1)).thenReturn(true);

    assertThatThrownBy(() -> lock.runIfAcquired("ns", "name", () -> null))
        .isInstanceOf(NullPointerException.class)
        .hasMessageContaining("returned null");
  }

  @Test
  void closesConnectionWhenAcquireQueryFails() throws Exception {
    when(statement.executeQuery()).thenThrow(new SQLException("query failed"));
    assertThatThrownBy(() -> lock.runIfAcquired("ns", "name", () -> "x"))
        .isInstanceOf(IllegalStateException.class)
        .hasCauseInstanceOf(SQLException.class);
    verify(connection).close();
  }

  @Test
  void abortsWhenUnlockThrowsAndCloseAlsoFails() throws Exception {
    when(resultSet.next()).thenReturn(true);
    when(resultSet.getBoolean(1)).thenReturn(true);
    PreparedStatement unlockStatement = mock(PreparedStatement.class);
    when(connection.prepareStatement(anyString())).thenReturn(statement, unlockStatement);
    when(unlockStatement.executeQuery()).thenThrow(new SQLException("unlock failed"));
    org.mockito.Mockito.doThrow(new SQLException("abort failed"))
        .when(connection).abort(org.mockito.ArgumentMatchers.any());
    org.mockito.Mockito.doThrow(new SQLException("close failed")).when(connection).close();

    assertThat(lock.runIfAcquired("ns", "name", () -> "ok")).contains("ok");
  }
}
