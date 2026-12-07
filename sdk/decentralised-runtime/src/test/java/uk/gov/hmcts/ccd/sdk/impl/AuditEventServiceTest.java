package uk.gov.hmcts.ccd.sdk.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.Method;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedAuditEvent;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.reform.ccd.client.model.SignificantItem;

class AuditEventServiceTest {

  private NamedParameterJdbcTemplate jdbc;
  private AuditEventService service;

  @BeforeEach
  void setUp() {
    jdbc = mock(NamedParameterJdbcTemplate.class);
    service = new AuditEventService(jdbc, new ObjectMapper(), Optional.empty(), mock(ResolvedConfigRegistry.class));
  }

  @Test
  void loadHistoryDelegatesToJdbc() {
    DecentralisedAuditEvent event = new DecentralisedAuditEvent();
    when(jdbc.query(anyString(), any(Map.class), any(RowMapper.class))).thenReturn(List.of(event));

    assertThat(service.loadHistory(12L)).containsExactly(event);
    assertThat(service.loadHistory(12L, List.of("create", "update"))).containsExactly(event);
  }

  @Test
  void loadHistoryEventNotFoundBecomes404() {
    when(jdbc.queryForObject(anyString(), any(Map.class), any(RowMapper.class)))
        .thenThrow(new EmptyResultDataAccessException(1));

    assertThatThrownBy(() -> service.loadHistoryEvent(1L, 99L))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void validateSignificantItemAcceptsBlankAndRejectsBadUrl() throws Exception {
    Method validate = AuditEventService.class.getDeclaredMethod(
        "validateSignificantItem", SignificantItem.class);
    validate.setAccessible(true);

    SignificantItem blank = mock(SignificantItem.class);
    when(blank.getType()).thenReturn(" ");
    when(blank.getDescription()).thenReturn("desc");
    when(blank.getUrl()).thenReturn("http://example");
    validate.invoke(service, blank);

    SignificantItem badUrl = mock(SignificantItem.class);
    when(badUrl.getType()).thenReturn("DOCUMENT");
    when(badUrl.getDescription()).thenReturn("desc");
    when(badUrl.getUrl()).thenReturn("not a url");
    assertThatThrownBy(() -> validate.invoke(service, badUrl))
        .hasCauseInstanceOf(CallbackValidationException.class);
  }

  @Test
  void saveSignificantItemSkipsIncompleteItems() throws Exception {
    Method save = AuditEventService.class.getDeclaredMethod(
        "saveSignificantItem", long.class, SignificantItem.class);
    save.setAccessible(true);

    SignificantItem incomplete = mock(SignificantItem.class);
    when(incomplete.getType()).thenReturn("DOCUMENT");
    when(incomplete.getDescription()).thenReturn(" ");
    when(incomplete.getUrl()).thenReturn("http://example");
    save.invoke(service, 1L, incomplete);
  }

  @Test
  @SuppressWarnings("unchecked")
  void mapAuditEventReadsResultSetIncludingSignificantItem() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("id")).thenReturn(5L);
    when(rs.getString("event_id")).thenReturn("create");
    when(rs.getString("event_name")).thenReturn("Create");
    when(rs.getString("summary")).thenReturn("sum");
    when(rs.getString("description")).thenReturn("desc");
    when(rs.getString("user_id")).thenReturn("u1");
    when(rs.getString("user_first_name")).thenReturn("A");
    when(rs.getString("user_last_name")).thenReturn("B");
    when(rs.getString("case_type_id")).thenReturn("CT");
    when(rs.getInt("case_type_version")).thenReturn(1);
    when(rs.getString("state_id")).thenReturn("Open");
    when(rs.getString("state_name")).thenReturn("Open");
    when(rs.getObject(eq("created_date"), eq(LocalDateTime.class))).thenReturn(LocalDateTime.of(2024, 1, 2, 3, 4));
    when(rs.getString("proxied_by")).thenReturn(null);
    when(rs.getString("proxied_by_first_name")).thenReturn(null);
    when(rs.getString("proxied_by_last_name")).thenReturn(null);
    when(rs.getString("security_classification")).thenReturn("PUBLIC");
    when(rs.getString("significant_item_type")).thenReturn("DOCUMENT");
    when(rs.getString("significant_item_description")).thenReturn("doc");
    when(rs.getString("significant_item_url")).thenReturn("http://dm/1");
    when(rs.getString("data")).thenReturn("{}");
    when(rs.getLong("case_reference")).thenReturn(99L);

    Method map = AuditEventService.class.getDeclaredMethod("mapAuditEvent", ResultSet.class, int.class);
    map.setAccessible(true);
    DecentralisedAuditEvent mapped = (DecentralisedAuditEvent) map.invoke(service, rs, 1);

    assertThat(mapped.getId()).isEqualTo(5L);
    assertThat(mapped.getCaseReference()).isEqualTo(99L);
    assertThat(mapped.getEvent().getSignificantItem().getType()).isEqualTo("DOCUMENT");

    when(rs.getString("significant_item_type")).thenReturn(null);
    DecentralisedAuditEvent withoutItem = (DecentralisedAuditEvent) map.invoke(service, rs, 1);
    assertThat(withoutItem.getEvent().getSignificantItem()).isNull();
  }
}
