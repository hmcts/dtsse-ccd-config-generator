package uk.gov.hmcts.ccd.sdk.impl;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.collect.ImmutableSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedCaseDetails;
import uk.gov.hmcts.ccd.domain.model.definition.CaseDetails;
import uk.gov.hmcts.ccd.sdk.CaseView;
import uk.gov.hmcts.ccd.sdk.CaseViewRequest;
import uk.gov.hmcts.ccd.sdk.ConfigBuilderImpl;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.api.CCD;
import uk.gov.hmcts.ccd.sdk.api.HasRole;
import uk.gov.hmcts.ccd.sdk.runtime.TaskListRuntime;

class CaseProjectionTaskListTest {

  enum Phase {
    Open
  }

  enum Role implements HasRole {
    CASEWORKER;

    @Override
    public String getRole() {
      return "caseworker";
    }

    @Override
    public String getCaseTypePermissions() {
      return "CRU";
    }
  }

  static class Claim {
    @CCD(label = "Country")
    private String country;

    public String getCountry() {
      return country;
    }

    public void setCountry(String country) {
      this.country = country;
    }
  }

  static class ClaimView implements CaseView<Claim, Phase> {
    @Override
    public Claim getCase(CaseViewRequest<Phase> request, Claim blobCase) {
      return blobCase;
    }
  }

  private final CaseDataRepository repository = mock(CaseDataRepository.class);
  private final TaskListRuntime taskLists = mock(TaskListRuntime.class);
  private CaseProjectionService service;

  @BeforeEach
  @SuppressWarnings("unchecked")
  void setUp() {
    var config = new ResolvedCCDConfig<>(Claim.class, Phase.class, Role.class, Map.of(),
        ImmutableSet.of(Phase.Open));
    var builder = new ConfigBuilderImpl<>(config);
    builder.caseType("TL", "Task list", "Task list");
    builder.jurisdiction("TLJ", "Task list", "Jurisdiction");
    var registry = new ResolvedConfigRegistry(List.of(builder.build()));
    var definitions = mock(DefinitionRegistry.class);
    when(definitions.find(any())).thenReturn(Optional.empty());
    var provider = mock(ObjectProvider.class);
    when(provider.getIfAvailable()).thenReturn(taskLists);
    service = new CaseProjectionService(repository, new ObjectMapper(), List.of(new ClaimView()), registry,
        definitions, provider);
    when(repository.getCase(anyLong())).thenAnswer(call -> stored(call.getArgument(0)));
    when(repository.getCases(any())).thenAnswer(call -> ((List<Long>) call.getArgument(0)).stream()
        .map(CaseProjectionTaskListTest::stored).toList());
  }

  private static DecentralisedCaseDetails stored(long reference) {
    var details = new CaseDetails();
    details.setReference(reference);
    details.setCaseTypeId("TL");
    details.setState("Open");
    details.setData(new HashMap<>());
    var raw = new DecentralisedCaseDetails();
    raw.setCaseDetails(details);
    return raw;
  }

  @Test
  void aSingleCaseRequestIsACaseViewAndGetsTheTaskListFields() {
    service.load(List.of(1L));

    verify(taskLists).addViewFields(eq("TL"), eq(1L), eq("Open"), any());
  }

  @Test
  void aRequestForSeveralCasesDoesNotGetThem() {
    service.load(List.of(1L, 2L));

    verify(taskLists, never()).addViewFields(any(), anyLong(), any(), any());
  }

  @Test
  void theSnapshotOfASubmittedEventDoesNotGetThem() {
    service.load(1L);

    verify(taskLists, never()).addViewFields(any(), anyLong(), any(), any());
  }
}
