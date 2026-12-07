package uk.gov.hmcts.ccd.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

class CaseReindexingServiceTest {

  @Test
  void countsAndEnqueuesWithConfiguredOffset() {
    NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    when(jdbc.queryForObject(anyString(), anyMap(), eq(Long.class))).thenReturn(3L);
    when(jdbc.update(anyString(), anyMap())).thenReturn(2);

    CaseReindexingService service = new CaseReindexingService(jdbc, 10);
    assertThat(service.countCasesModifiedSince(LocalDate.of(2024, 1, 1))).isEqualTo(3L);
    assertThat(service.enqueueCasesModifiedSince(LocalDate.of(2024, 1, 1))).isEqualTo(2);
    verify(jdbc).queryForObject(anyString(), anyMap(), eq(Long.class));
    verify(jdbc).update(anyString(), anyMap());
  }

  @Test
  void defaultConstructorAndNegativeOffsetGuard() {
    NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    assertThat(new CaseReindexingService(jdbc)).isNotNull();
    assertThatThrownBy(() -> new CaseReindexingService(jdbc, -1))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("must not be negative");
  }
}
