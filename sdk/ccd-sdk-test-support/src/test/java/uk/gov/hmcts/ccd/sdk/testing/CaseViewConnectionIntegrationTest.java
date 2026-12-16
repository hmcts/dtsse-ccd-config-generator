package uk.gov.hmcts.ccd.sdk.testing;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.util.Set;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.stereotype.Component;
import org.springframework.test.context.TestPropertySource;
import uk.gov.hmcts.ccd.sdk.CaseView;
import uk.gov.hmcts.ccd.sdk.CaseViewRequest;
import uk.gov.hmcts.ccd.sdk.api.CCDConfig;
import uk.gov.hmcts.ccd.sdk.api.DecentralisedConfigBuilder;
import uk.gov.hmcts.ccd.sdk.api.HasRole;

/**
 * A case view that holds a connection while it reads through a JdbcTemplate, as a JPA view does under open-in-view
 * while it reads case event history. With a pool of one connection the read only completes if the load shares one.
 * Flyway migrates through its own connection, as it needs two.
 */
@CcdSdkTest(components = {
    CaseViewConnectionIntegrationTest.BaseConfig.class,
    CaseViewConnectionIntegrationTest.ConnectionHoldingView.class
})
@TestPropertySource(properties = {
    "spring.datasource.hikari.maximum-pool-size=1",
    "spring.datasource.hikari.connection-timeout=1000",
    "spring.flyway.url=jdbc:tc:postgresql:15-alpine:///ccd"
})
class CaseViewConnectionIntegrationTest {

  @Autowired
  private CcdEventTestSupport<TestCase, TestState> events;

  @Test
  void viewingACaseUsesOneReadOnlyConnection() {
    long reference = events.seed(TestState.Open, new TestCase("stored"));

    assertThat(events.view(reference).value()).isEqualTo("stored (read again)");
  }

  record TestCase(String value) {
  }

  enum TestState {
    Open
  }

  enum TestRole implements HasRole {
    User;

    @Override
    public String getRole() {
      return "caseworker";
    }

    @Override
    public String getCaseTypePermissions() {
      return "CRUD";
    }
  }

  @Component
  static class BaseConfig implements CCDConfig<TestCase, TestState, TestRole> {
    @Override
    public void configureDecentralised(DecentralisedConfigBuilder<TestCase, TestState, TestRole> builder) {
      builder.caseType("TestCase", "TestCase", "TestCase");
      builder.jurisdiction("TEST", "Test", "Test");
    }
  }

  @Component
  static class ConnectionHoldingView implements CaseView<TestCase, TestState> {
    private final DataSource dataSource;
    private final JdbcTemplate jdbc;

    ConnectionHoldingView(DataSource dataSource, JdbcTemplate jdbc) {
      this.dataSource = dataSource;
      this.jdbc = jdbc;
    }

    @Override
    public Set<String> caseTypeIds() {
      return Set.of("TestCase");
    }

    @Override
    public TestCase getCase(CaseViewRequest<TestState> request, TestCase blobCase) {
      Connection held = DataSourceUtils.getConnection(dataSource);
      try {
        assertThat(jdbc.queryForObject("show transaction_read_only", String.class)).isEqualTo("on");
        String value = jdbc.queryForObject("select data ->> 'value' from ccd.case_data where reference = ?",
            String.class, request.caseRef());
        return new TestCase(value + " (read again)");
      } finally {
        DataSourceUtils.releaseConnection(held, dataSource);
      }
    }
  }
}
