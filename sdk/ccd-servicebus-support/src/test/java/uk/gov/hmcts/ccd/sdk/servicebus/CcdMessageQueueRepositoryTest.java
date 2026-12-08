package uk.gov.hmcts.ccd.sdk.servicebus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.Method;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class CcdMessageQueueRepositoryTest {

  private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
  private final ObjectMapper mapper = new ObjectMapper();
  private final CcdMessageQueueRepository repository = new CcdMessageQueueRepository(jdbc, mapper);

  @Test
  void markPublishedNoOpsForNullOrEmptyIds() {
    repository.markPublished(null, LocalDateTime.now());
    repository.markPublished(List.of(), LocalDateTime.now());
    verify(jdbc, never()).batchUpdate(anyString(),
        any(org.springframework.jdbc.core.BatchPreparedStatementSetter.class));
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
  void rowMapperParsesValidMessageJson() throws Exception {
    Method rowMapper = CcdMessageQueueRepository.class.getDeclaredMethod("rowMapper");
    rowMapper.setAccessible(true);
    @SuppressWarnings("unchecked")
    RowMapper<CcdMessageQueueRepository.MessageQueueCandidate> mapper =
        (RowMapper<CcdMessageQueueRepository.MessageQueueCandidate>) rowMapper.invoke(repository);

    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("id")).thenReturn(1L);
    when(rs.getLong("reference")).thenReturn(2L);
    when(rs.getString("message_type")).thenReturn("CASE_EVENT");
    when(rs.getTimestamp("time_stamp"))
        .thenReturn(Timestamp.valueOf(LocalDateTime.of(2026, 1, 1, 0, 0)));
    when(rs.getString("message_information")).thenReturn("{\"event\":\"create\"}");

    var candidate = mapper.mapRow(rs, 0);
    assertThat(candidate.id()).isEqualTo(1L);
    assertThat(candidate.reference()).isEqualTo(2L);
    assertThat(candidate.messageType()).isEqualTo("CASE_EVENT");
    assertThat(candidate.payload().path("event").asText()).isEqualTo("create");
  }

  @Test
  void rowMapperRejectsInvalidMessageJson() throws Exception {
    Method rowMapper = CcdMessageQueueRepository.class.getDeclaredMethod("rowMapper");
    rowMapper.setAccessible(true);
    @SuppressWarnings("unchecked")
    RowMapper<CcdMessageQueueRepository.MessageQueueCandidate> mapper =
        (RowMapper<CcdMessageQueueRepository.MessageQueueCandidate>) rowMapper.invoke(repository);

    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("id")).thenReturn(1L);
    when(rs.getLong("reference")).thenReturn(2L);
    when(rs.getString("message_type")).thenReturn("CASE_EVENT");
    when(rs.getTimestamp("time_stamp"))
        .thenReturn(Timestamp.valueOf(LocalDateTime.of(2026, 1, 1, 0, 0)));
    when(rs.getString("message_information")).thenReturn("{not-json");

    assertThatThrownBy(() -> mapper.mapRow(rs, 0))
        .isInstanceOf(DataRetrievalFailureException.class)
        .hasMessageContaining("Unable to parse message_information JSON");
  }
}
