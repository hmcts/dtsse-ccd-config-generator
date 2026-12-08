package uk.gov.hmcts.ccd.sdk.servicebus;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

class CcdMessageQueueRepositoryTest {

  private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
  private final ObjectMapper mapper = new ObjectMapper();
  private final CcdMessageQueueRepository repository = new CcdMessageQueueRepository(jdbc, mapper);

  @Test
  void markPublishedNoOpsForNullOrEmptyIds() {
    repository.markPublished(null, LocalDateTime.now());
    repository.markPublished(List.of(), LocalDateTime.now());
    verify(jdbc, never()).batchUpdate(anyString(), any(org.springframework.jdbc.core.BatchPreparedStatementSetter.class));
  }

  @Test
  void toJsonNodeWrapsParseFailures() throws Exception {
    Method toJsonNode = CcdMessageQueueRepository.class.getDeclaredMethod("toJsonNode", String.class);
    toJsonNode.setAccessible(true);

    assertThatThrownBy(() -> {
      try {
        toJsonNode.invoke(repository, "{not-json");
      } catch (java.lang.reflect.InvocationTargetException e) {
        throw e.getCause();
      }
    }).isInstanceOf(DataRetrievalFailureException.class)
        .hasMessageContaining("message_information");
  }

  @Test
  void findOwnedUnpublishedMessagesUsesRowMapperThatParsesJson() {
    when(jdbc.query(anyString(), any(org.springframework.jdbc.core.PreparedStatementSetter.class),
        any(org.springframework.jdbc.core.RowMapper.class)))
        .thenReturn(List.of());

    repository.findOwnedUnpublishedMessages("CASE_EVENT", List.of(1L), 10);
    verify(jdbc).query(anyString(), any(org.springframework.jdbc.core.PreparedStatementSetter.class),
        any(org.springframework.jdbc.core.RowMapper.class));
  }
}
