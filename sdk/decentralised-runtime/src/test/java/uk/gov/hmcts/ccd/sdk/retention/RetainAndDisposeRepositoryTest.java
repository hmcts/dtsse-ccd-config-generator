package uk.gov.hmcts.ccd.sdk.retention;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ccd.sdk.RetainAndDisposePolicy.DISPOSAL_STATE_ID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

class RetainAndDisposeRepositoryTest {

  @Test
  void deletePendingDisposalCaseFailsWhenNoRowDeleted() {
    JdbcClient db = mock(JdbcClient.class);
    JdbcClient.StatementSpec statement = mock(JdbcClient.StatementSpec.class);
    when(db.sql(anyString())).thenReturn(statement);
    when(statement.param(anyString(), org.mockito.ArgumentMatchers.any())).thenReturn(statement);
    when(statement.update()).thenReturn(0);

    RetainAndDisposeRepository repository = new RetainAndDisposeRepository(db);
    RetainAndDisposeCase disposalCase = new RetainAndDisposeCase(9L, "JUR", "CASE", DISPOSAL_STATE_ID);

    assertThatThrownBy(() -> repository.deletePendingDisposalCase(disposalCase))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("Expected to delete local case 9 but deleted 0");
  }
}
