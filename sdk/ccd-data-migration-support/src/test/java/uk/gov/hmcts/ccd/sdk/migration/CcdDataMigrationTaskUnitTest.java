package uk.gov.hmcts.ccd.sdk.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.time.Clock;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;

class CcdDataMigrationTaskUnitTest {

  @Test
  void constructorsRejectNullDependencies() {
    NamedParameterJdbcTemplate db = new NamedParameterJdbcTemplate(mock(DataSource.class));
    PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
    TransactionOperations ops = mock(TransactionOperations.class);
    CcdDataMigrationTaskOptions options = options();

    assertThatThrownBy(() -> new CcdDataMigrationTask(null, tx, options, () -> false))
        .isInstanceOf(NullPointerException.class)
        .hasMessageContaining("db");
    assertThatThrownBy(() -> new CcdDataMigrationTask(db, (TransactionOperations) null, options, () -> false))
        .isInstanceOf(NullPointerException.class)
        .hasMessageContaining("transaction");
    assertThatThrownBy(() -> new CcdDataMigrationTask(db, ops, null, () -> false))
        .isInstanceOf(NullPointerException.class)
        .hasMessageContaining("options");
    assertThatThrownBy(() -> new CcdDataMigrationTask(db, ops, options, null, () -> false))
        .isInstanceOf(NullPointerException.class)
        .hasMessageContaining("clock");
    assertThatThrownBy(() -> new CcdDataMigrationTask(db, ops, options, Clock.systemUTC(), null))
        .isInstanceOf(NullPointerException.class)
        .hasMessageContaining("decentralisedRuntimeEnabled");
  }

  @Test
  void environmentConstructorReadsDecentralisedProperty() {
    NamedParameterJdbcTemplate db = new NamedParameterJdbcTemplate(mock(DataSource.class));
    PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
    Environment environment = mock(Environment.class);
    when(environment.getProperty("ccd.sdk.decentralised", Boolean.class, false)).thenReturn(true);

    CcdDataMigrationTask task = new CcdDataMigrationTask(db, tx, options(), environment);

    assertThatThrownBy(task::runMigration)
        .isInstanceOf(CcdDataMigrationException.class)
        .hasMessageContaining("decentralised runtime is enabled");
  }

  @Test
  void environmentConstructorRejectsNullEnvironment() throws Exception {
    Method method = CcdDataMigrationTask.class.getDeclaredMethod(
        "decentralisedRuntimeEnabled", Environment.class);
    method.setAccessible(true);

    assertThatThrownBy(() -> method.invoke(null, new Object[]{null}))
        .hasCauseInstanceOf(NullPointerException.class)
        .cause()
        .hasMessageContaining("environment");
  }

  @Test
  void defaultDecentralisedRuntimeEnabledReadsSystemProperty() throws Exception {
    Method method = CcdDataMigrationTask.class.getDeclaredMethod("defaultDecentralisedRuntimeEnabled");
    method.setAccessible(true);
    String previous = System.getProperty("ccd.sdk.decentralised");
    try {
      System.clearProperty("ccd.sdk.decentralised");
      assertThat((Boolean) method.invoke(null)).isFalse();

      System.setProperty("ccd.sdk.decentralised", "true");
      assertThat((Boolean) method.invoke(null)).isTrue();

      System.setProperty("ccd.sdk.decentralised", "false");
      assertThat((Boolean) method.invoke(null)).isFalse();
    } finally {
      if (previous == null) {
        System.clearProperty("ccd.sdk.decentralised");
      } else {
        System.setProperty("ccd.sdk.decentralised", previous);
      }
    }
  }

  @Test
  void isTrueTreatsNullAsFalse() throws Exception {
    Method method = CcdDataMigrationTask.class.getDeclaredMethod("isTrue", String.class);
    method.setAccessible(true);

    assertThat((Boolean) method.invoke(null, new Object[]{null})).isFalse();
    assertThat((Boolean) method.invoke(null, "true")).isTrue();
    assertThat((Boolean) method.invoke(null, "TRUE")).isTrue();
    assertThat((Boolean) method.invoke(null, "false")).isFalse();
  }

  @Test
  void defaultTransactionManagerRequiresDataSource() throws Exception {
    Method method = CcdDataMigrationTask.class.getDeclaredMethod(
        "defaultTransactionManager", NamedParameterJdbcTemplate.class);
    method.setAccessible(true);

    JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    when(jdbcTemplate.getDataSource()).thenReturn(null);
    NamedParameterJdbcTemplate withoutDs = mock(NamedParameterJdbcTemplate.class);
    when(withoutDs.getJdbcTemplate()).thenReturn(jdbcTemplate);

    assertThatThrownBy(() -> method.invoke(null, withoutDs))
        .hasCauseInstanceOf(IllegalArgumentException.class)
        .cause()
        .hasMessageContaining("DataSource");

    DataSource dataSource = mock(DataSource.class);
    when(jdbcTemplate.getDataSource()).thenReturn(dataSource);
    Object manager = method.invoke(null, withoutDs);
    assertThat(manager).isInstanceOf(PlatformTransactionManager.class);
  }

  @Test
  void advisoryLockRequiresDataSource() {
    JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    when(jdbcTemplate.getDataSource()).thenReturn(null);
    NamedParameterJdbcTemplate db = mock(NamedParameterJdbcTemplate.class);
    when(db.getJdbcTemplate()).thenReturn(jdbcTemplate);

    CcdDataMigrationTask task = new CcdDataMigrationTask(
        db,
        mock(TransactionOperations.class),
        options(),
        () -> false
    );

    assertThatThrownBy(task::runMigration)
        .isInstanceOf(CcdDataMigrationException.class)
        .hasMessageContaining("must expose a DataSource");
  }

  @Test
  void threeArgConstructorUsesDefaultDecentralisedFlag() {
    NamedParameterJdbcTemplate db = new NamedParameterJdbcTemplate(mock(DataSource.class));
    String previous = System.getProperty("ccd.sdk.decentralised");
    try {
      System.setProperty("ccd.sdk.decentralised", "true");
      CcdDataMigrationTask task = new CcdDataMigrationTask(
          db,
          mock(PlatformTransactionManager.class),
          options()
      );
      assertThatThrownBy(task::runMigration)
          .isInstanceOf(CcdDataMigrationException.class)
          .hasMessageContaining("decentralised runtime is enabled");
    } finally {
      if (previous == null) {
        System.clearProperty("ccd.sdk.decentralised");
      } else {
        System.setProperty("ccd.sdk.decentralised", previous);
      }
    }
  }

  private static CcdDataMigrationTaskOptions options() {
    return CcdDataMigrationTaskOptions.builder(List.of("TestCase"))
        .sourceJurisdiction("TEST")
        .build();
  }
}
