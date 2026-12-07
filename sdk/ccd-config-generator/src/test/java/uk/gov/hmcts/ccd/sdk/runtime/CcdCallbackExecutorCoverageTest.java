package uk.gov.hmcts.ccd.sdk.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.collect.ImmutableMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import uk.gov.hmcts.ccd.sdk.CoverageTestSupport;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.api.Event;
import uk.gov.hmcts.ccd.sdk.api.callback.AboutToStartOrSubmitResponse;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalEventId;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalStartResponse;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalSubmitResponse;
import uk.gov.hmcts.reform.ccd.client.model.CallbackRequest;
import uk.gov.hmcts.reform.ccd.client.model.CaseDetails;
import uk.gov.hmcts.reform.fpl.enums.State;
import uk.gov.hmcts.reform.fpl.enums.UserRole;
import uk.gov.hmcts.reform.fpl.model.CaseData;

public class CcdCallbackExecutorCoverageTest {

  private ResolvedConfigRegistry registry;
  private ObjectProvider<ExternalUserResolver> users;
  private CcdCallbackExecutor executor;
  private ResolvedCCDConfig config;
  private Event<CaseData, UserRole, State> aboutToStartEvent;

  @Before
  @SuppressWarnings({"rawtypes", "unchecked"})
  public void setUp() {
    registry = mock(ResolvedConfigRegistry.class);
    users = mock(ObjectProvider.class);
    config = mock(ResolvedCCDConfig.class);
    when(config.getCaseType()).thenReturn("CT");
    when(config.getCaseClass()).thenReturn((Class) CaseData.class);
    when(config.getStateClass()).thenReturn((Class) State.class);
    when(registry.getAll()).thenReturn(List.of((ResolvedCCDConfig) config));
    when(registry.find("CT")).thenReturn(Optional.of((ResolvedCCDConfig) config));
    when(registry.getRequired("CT")).thenReturn((ResolvedCCDConfig) config);
    when(registry.applyPreEventHooks(eq("CT"), any())).thenAnswer(inv -> inv.getArgument(1));
    when(registry.applyPostEventHooks(eq("CT"), any(), any(), any(), any()))
        .thenAnswer(inv -> inv.getArgument(4));

    Event.EventBuilder<CaseData, UserRole, State> startBuilder = Event.EventBuilder.builder(
            "start", CaseData.class, CoverageTestSupport.propertyUtils(), Set.of(State.Open), Set.of(State.Open));
    startBuilder
        .aboutToStartCallback(details -> response(details.getData()))
        .aboutToSubmitCallback((details, before) -> response(details.getData()))
        .submittedCallback((details, before) ->
            uk.gov.hmcts.reform.ccd.client.model.SubmittedCallbackResponse.builder().build());
    startBuilder.fields()
        .page("page1", (details, before) -> response(details.getData()));
    aboutToStartEvent = startBuilder.doBuild();
    when(config.getEvents()).thenReturn((ImmutableMap) ImmutableMap.of("start", aboutToStartEvent));

    executor = new CcdCallbackExecutor(registry, new ObjectMapper(), users);
  }

  @Test
  @SuppressWarnings("unchecked")
  public void aboutToStartSubmitMidAndHooksHappyPaths() {
    CallbackRequest request = callback("start", Map.of("caseName", "n"), "Open");

    assertThat(executor.aboutToStart(request, "Bearer x", null).getData()).isInstanceOf(CaseData.class);
    assertThat(((CaseData) executor.aboutToSubmit(request).getData()).getCaseName()).isEqualTo("n");
    assertThat(executor.postEventHooksWithoutHandler(request).getData()).isInstanceOf(CaseData.class);
    assertThat(executor.submitted(request)).isNotNull();
    assertThat(executor.midEvent(request, "page1").getData()).isInstanceOf(CaseData.class);
  }

  @Test
  @SuppressWarnings({"rawtypes", "unchecked"})
  public void externalStartRequiresUserResolverAndSerialisesPayload() {
    ExternalEventId<String, String> id = ExternalEventId.of("ext", String.class, String.class);
    Event.EventBuilder<CaseData, UserRole, State> builder = Event.EventBuilder.builder(
        "ext", CaseData.class, CoverageTestSupport.propertyUtils(), Set.of(State.Open), Set.of(State.Open));
    builder.external(id, req -> ExternalSubmitResponse.<State>accepted("sum", "desc").movingTo(State.Open));
    builder.externalStartHandler(request -> ExternalStartResponse.started("hello"));
    Event<CaseData, UserRole, State> external = builder.doBuild();
    when(config.getEvents()).thenReturn((ImmutableMap) ImmutableMap.of("ext", external));

    assertThatThrownBy(() -> executor.aboutToStart(callback("ext", Map.of(), "Open"), "Bearer x", null))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("decentralised runtime");

    ExternalUserResolver resolver = mock(ExternalUserResolver.class);
    when(users.getIfAvailable()).thenReturn(resolver);
    when(resolver.resolve(any())).thenReturn(mock(uk.gov.hmcts.ccd.sdk.api.external.ExternalUser.class));
    executor = new CcdCallbackExecutor(registry, new ObjectMapper(), users);

    AboutToStartOrSubmitResponse<?, ?> started =
        executor.aboutToStart(callback("ext", new HashMap<>(Map.of("k", "v")), "Open"), "Bearer x", "{}");
    @SuppressWarnings("unchecked")
    Map<String, Object> startedData = (Map<String, Object>) started.getData();
    assertThat(startedData).containsKey(uk.gov.hmcts.ccd.sdk.api.DecentralisedConfigBuilder.PAYLOAD_FIELD);
  }

  @Test
  @SuppressWarnings({"rawtypes", "unchecked"})
  public void missingConfigEventCallbackAndPageAreNotFound() {
    assertThatThrownBy(() -> executor.aboutToStart(callback("missing", Map.of(), "Open"), null, null))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.NOT_FOUND);

    when(registry.find("CT")).thenReturn(Optional.empty());
    assertThatThrownBy(() -> executor.aboutToStart(callback("start", Map.of(), "Open"), null, null))
        .isInstanceOf(ResponseStatusException.class);

    when(registry.find("CT")).thenReturn(Optional.of((ResolvedCCDConfig) config));
    Event.EventBuilder<CaseData, UserRole, State> noCb = Event.EventBuilder.builder(
        "nocb", CaseData.class, CoverageTestSupport.propertyUtils(), Set.of(State.Open), Set.of(State.Open));
    when(config.getEvents()).thenReturn((ImmutableMap) ImmutableMap.of("nocb", noCb.doBuild()));
    assertThatThrownBy(() -> executor.aboutToStart(callback("nocb", Map.of(), "Open"), null, null))
        .isInstanceOf(ResponseStatusException.class);

    when(config.getEvents()).thenReturn((ImmutableMap) ImmutableMap.of("start", aboutToStartEvent));
    assertThatThrownBy(() -> executor.midEvent(callback("start", Map.of(), "Open"), "missing-page"))
        .isInstanceOf(ResponseStatusException.class);
  }

  @Test
  public void convertCaseDetailsHandlesUnknownTypeAndPreHookFailures() {
    CaseDetails details = CaseDetails.builder().caseTypeId("UNKNOWN").data(Map.of()).build();
    assertThatThrownBy(() -> executor.convertCaseDetails(details))
        .isInstanceOf(ResponseStatusException.class);

    when(registry.applyPreEventHooks(eq("CT"), any())).thenThrow(new RuntimeException("hook"));
    CaseDetails ok = CaseDetails.builder().caseTypeId("CT").data(Map.of("caseName", "x")).state("Open").build();
    assertThat(executor.convertCaseDetails(ok).getData()).isNotNull();
  }

  @Test
  public void clientContextParsesJsonBase64AndRejectsGarbage() throws Exception {
    var method = CcdCallbackExecutor.class.getDeclaredMethod("clientContext", String.class);
    method.setAccessible(true);

    assertThat(method.invoke(executor, new Object[]{null})).isNotNull();
    assertThat(method.invoke(executor, " ")).isNotNull();
    assertThat(method.invoke(executor, "{\"x\":1}")).isNotNull();

    String encoded = java.util.Base64.getEncoder().encodeToString("{\"y\":2}".getBytes());
    assertThat(method.invoke(executor, "[" + encoded + "]")).isNotNull();

    uk.gov.hmcts.ccd.sdk.api.external.ClientContext ctx =
        (uk.gov.hmcts.ccd.sdk.api.external.ClientContext) method.invoke(executor, "!!!not-json!!!");
    assertThatThrownBy(() -> ctx.as(Map.class)).isInstanceOf(RuntimeException.class);
  }


  private static AboutToStartOrSubmitResponse<CaseData, State> response(CaseData data) {
    return AboutToStartOrSubmitResponse.<CaseData, State>builder().data(data).build();
  }

  private static CallbackRequest callback(String eventId, Map<String, Object> data, String state) {
    return CallbackRequest.builder()
        .eventId(eventId)
        .caseDetails(CaseDetails.builder().id(1L).caseTypeId("CT").state(state).data(data).build())
        .caseDetailsBefore(CaseDetails.builder().id(1L).caseTypeId("CT").state(state).data(data).build())
        .build();
  }
}
