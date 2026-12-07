package uk.gov.hmcts.ccd.sdk.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedCaseDetails;
import uk.gov.hmcts.ccd.domain.model.definition.CaseDetails;
import uk.gov.hmcts.ccd.sdk.CaseView;
import uk.gov.hmcts.ccd.sdk.CaseViewRequest;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;

class CaseProjectionServiceBindingTest {

  private enum State { Open, Closed }

  private static final class CaseData {
    public String name;
  }

  private static final class TypedView implements CaseView<CaseData, State> {
    private final Set<String> caseTypes;
    private final CaseData projected;

    TypedView(Set<String> caseTypes, CaseData projected) {
      this.caseTypes = caseTypes;
      this.projected = projected;
    }

    @Override
    public Set<String> caseTypeIds() {
      return caseTypes;
    }

    @Override
    public CaseData getCase(CaseViewRequest<State> request, CaseData blobCase) {
      return projected;
    }
  }

  @SuppressWarnings("rawtypes")
  private static final class RawView implements CaseView {
    @Override
    public Object getCase(CaseViewRequest request) {
      return new CaseData();
    }
  }

  private static final class MatchingGenericsView implements CaseView<CaseData, State> {
    @Override
    public CaseData getCase(CaseViewRequest<State> request, CaseData blobCase) {
      return blobCase;
    }
  }

  @Test
  void rejectsEmptyCaseViews() {
    assertThatThrownBy(() -> service(List.of(), Map.of()).load(1L))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("At least one CaseView");
  }

  @Test
  void rejectsUnknownExplicitCaseType() {
    CaseView<?, ?> view = new TypedView(Set.of("Missing"), new CaseData());
    assertThatThrownBy(() -> service(List.of(view), Map.of()).load(1L))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("unknown case type");
  }

  @Test
  void rejectsDuplicateCaseViewsForSameType() {
    CaseData projected = new CaseData();
    CaseView<?, ?> first = new TypedView(Set.of("CT"), projected);
    CaseView<?, ?> second = new TypedView(Set.of("CT"), projected);
    Map<String, ResolvedCCDConfig<?, ?, ?>> configs = Map.of("CT", config(CaseData.class, State.class));

    assertThatThrownBy(() -> service(List.of(first, second), configs).load(1L))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Multiple CaseView");
  }

  @Test
  void rejectsRawCaseViewThatCannotMatchCaseTypes() {
    // Raw CaseView still resolves StateType to Enum via its bound, so binding fails at case-type
    // matching rather than the earlier "must declare an enum state type" guard.
    assertThatThrownBy(() -> service(List.of(new RawView()), Map.of()).load(1L))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Unable to match CaseView");
  }

  @Test
  void rejectsWhenGenericsMatchNoCaseType() {
    assertThatThrownBy(() ->
        service(List.of(new MatchingGenericsView()), Map.of("Other", config(Map.class, State.class))).load(1L))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Unable to match CaseView");
  }

  @Test
  void rejectsWhenGenericsMatchMultipleCaseTypes() {
    Map<String, ResolvedCCDConfig<?, ?, ?>> configs = Map.of(
        "A", config(CaseData.class, State.class),
        "B", config(CaseData.class, State.class)
    );
    assertThatThrownBy(() -> service(List.of(new MatchingGenericsView()), configs).load(1L))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("matches multiple case types");
  }

  @Test
  void rejectsLoadWhenCaseTypeHasNoBinding() {
    CaseData projected = new CaseData();
    projected.name = "ok";
    CaseView<?, ?> view = new TypedView(Set.of("CT"), projected);
    Map<String, ResolvedCCDConfig<?, ?, ?>> configs = Map.of("CT", config(CaseData.class, State.class));
    CaseProjectionService service = service(List.of(view), configs);

    CaseDataRepository repo = mock(CaseDataRepository.class);
    when(repo.getCase(99L)).thenReturn(details("OTHER", "Open", Map.of()));
    // rebuild with mocked repo via reflection-free constructor path: recreate
    DefinitionRegistry definitions = mock(DefinitionRegistry.class);
    when(definitions.find("OTHER")).thenReturn(Optional.empty());
    ResolvedConfigRegistry registry = mock(ResolvedConfigRegistry.class);
    when(registry.asMap()).thenReturn(configs);
    CaseProjectionService mismatched = new CaseProjectionService(
        repo, new ObjectMapper(), List.of(view), registry, definitions);

    assertThatThrownBy(() -> mismatched.load(99L))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("No CaseView registered");
  }

  @Test
  void projectsMatchedCaseViaExplicitCaseType() {
    CaseData projected = new CaseData();
    projected.name = "projected";
    CaseView<?, ?> view = new TypedView(Set.of("CT"), projected);
    Map<String, ResolvedCCDConfig<?, ?, ?>> configs = Map.of("CT", config(CaseData.class, State.class));

    CaseDataRepository repo = mock(CaseDataRepository.class);
    when(repo.getCase(7L)).thenReturn(details("CT", "Open", Map.of("name", "blob")));
    when(repo.getCases(List.of(7L))).thenReturn(List.of(details("CT", "Open", Map.of("name", "blob"))));

    DefinitionRegistry definitions = mock(DefinitionRegistry.class);
    when(definitions.find("CT")).thenReturn(Optional.empty());
    ResolvedConfigRegistry registry = mock(ResolvedConfigRegistry.class);
    when(registry.asMap()).thenReturn(configs);

    CaseProjectionService service = new CaseProjectionService(
        repo, new ObjectMapper(), List.of(view), registry, definitions);

    DecentralisedCaseDetails loaded = service.load(7L);
    assertThat(loaded.getCaseDetails().getData()).containsKey("name");
    assertThat(service.load(List.of(7L))).hasSize(1);
  }

  private static CaseProjectionService service(
      List<CaseView<?, ?>> views, Map<String, ResolvedCCDConfig<?, ?, ?>> configs) {
    CaseDataRepository repo = mock(CaseDataRepository.class);
    when(repo.getCase(1L)).thenReturn(details("CT", "Open", Map.of()));
    DefinitionRegistry definitions = mock(DefinitionRegistry.class);
    when(definitions.find("CT")).thenReturn(Optional.empty());
    ResolvedConfigRegistry registry = mock(ResolvedConfigRegistry.class);
    when(registry.asMap()).thenReturn(configs);
    return new CaseProjectionService(repo, new ObjectMapper(), views, registry, definitions);
  }

  private static ResolvedCCDConfig<?, ?, ?> config(Class<?> caseClass, Class<? extends Enum<?>> stateClass) {
    ResolvedCCDConfig<?, ?, ?> config = mock(ResolvedCCDConfig.class);
    when(config.getCaseClass()).thenReturn((Class) caseClass);
    when(config.getStateClass()).thenReturn((Class) stateClass);
    return config;
  }

  private static DecentralisedCaseDetails details(String caseType, String state, Map<String, Object> data) {
    CaseDetails caseDetails = new CaseDetails();
    caseDetails.setReference(1L);
    caseDetails.setCaseTypeId(caseType);
    caseDetails.setState(state);
    caseDetails.setData(new ObjectMapper().convertValue(data, Map.class));
    DecentralisedCaseDetails raw = new DecentralisedCaseDetails();
    raw.setCaseDetails(caseDetails);
    return raw;
  }
}
