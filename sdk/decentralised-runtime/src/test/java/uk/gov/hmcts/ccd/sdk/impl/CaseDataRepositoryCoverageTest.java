package uk.gov.hmcts.ccd.sdk.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import uk.gov.hmcts.ccd.data.casedetails.SecurityClassification;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedCaseEvent;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedEventDetails;
import uk.gov.hmcts.ccd.domain.model.definition.CaseDetails;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;

class CaseDataRepositoryCoverageTest {

  private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
  private final ObjectMapper mapper = mock(ObjectMapper.class);
  private final ResolvedConfigRegistry configRegistry = mock(ResolvedConfigRegistry.class);
  private final CaseDataRepository repository = new CaseDataRepository(jdbc, mapper, configRegistry);

  @Test
  void getCasesReturnsEmptyForNullOrEmptyRefs() {
    assertThat(repository.getCases(null)).isEmpty();
    assertThat(repository.getCases(List.of())).isEmpty();
  }

  @Test
  void caseDetailsAtEventThrowsWhenMissing() {
    when(jdbc.query(anyString(), anyMap(), any(RowMapper.class))).thenReturn(List.of());

    assertThatThrownBy(() -> repository.caseDetailsAtEvent(1L, 2L))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("No case event found");
  }

  @Test
  void upsertSuppressesDiagnosticFailuresOnConcurrentUpdate() throws Exception {
    DecentralisedCaseEvent event = event();
    when(configRegistry.find("TestCase")).thenReturn(Optional.empty());
    when(mapper.writeValueAsString(any())).thenReturn("{}");

    when(jdbc.queryForObject(anyString(), anyMap(), any(RowMapper.class)))
        .thenThrow(new EmptyResultDataAccessException(1));
    when(jdbc.query(anyString(), anyMap(), any(RowMapper.class)))
        .thenThrow(new RuntimeException("diagnostic failed"));

    assertThatThrownBy(() -> repository.upsert(event, Optional.empty()))
        .isInstanceOf(EmptyResultDataAccessException.class)
        .satisfies(ex -> assertThat(ex.getSuppressed()).isNotEmpty());
  }

  @Test
  void serialiseEnforcedSupplementaryDataSkipsBlankServiceId() throws Exception {
    ResolvedCCDConfig<?, ?, ?> config = mock(ResolvedCCDConfig.class);
    when(config.getHmctsServiceId()).thenReturn("  ");
    when(configRegistry.find("TestCase")).thenReturn(Optional.of(config));
    when(mapper.writeValueAsString(any())).thenReturn("{}");
    when(jdbc.queryForObject(anyString(), anyMap(), any(RowMapper.class)))
        .thenReturn(new CaseDataRepository.Upserted(1L, 1L));

    assertThat(repository.upsert(event(), Optional.empty()).id()).isEqualTo(1L);
  }

  @Test
  void serialiseJsonNodeFailureIsPropagated() throws Exception {
    when(configRegistry.find("TestCase")).thenReturn(Optional.empty());
    when(mapper.writeValueAsString(any()))
        .thenThrow(new JsonProcessingException("boom") {});

    JsonNode data = JsonNodeFactory.instance.objectNode();
    assertThatThrownBy(() -> repository.upsert(event(), Optional.of(data)))
        .isInstanceOf(JsonProcessingException.class)
        .hasMessageContaining("boom");
  }

  private static DecentralisedCaseEvent event() {
    CaseDetails caseDetails = new CaseDetails();
    caseDetails.setReference(123L);
    caseDetails.setJurisdiction("TEST");
    caseDetails.setCaseTypeId("TestCase");
    caseDetails.setState("Open");
    caseDetails.setVersion(1);
    caseDetails.setSecurityClassification(SecurityClassification.PUBLIC);
    caseDetails.setData(Map.of());
    return DecentralisedCaseEvent.builder()
        .caseDetails(caseDetails)
        .eventDetails(DecentralisedEventDetails.builder()
            .caseType("TestCase")
            .eventId("update")
            .build())
        .internalCaseId(9L)
        .build();
  }
}
