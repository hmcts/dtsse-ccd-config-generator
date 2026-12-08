package uk.gov.hmcts.ccd.sdk.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.lang.reflect.Constructor;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedCaseDetails;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedSubmitEventResponse;
import uk.gov.hmcts.ccd.domain.model.definition.CaseDetails;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.api.DecentralisedConfigBuilder;
import uk.gov.hmcts.ccd.sdk.api.Event;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalEventId;

/** Mock-backed coverage of CcdEventTestSupport branches the Spring IT does not hit. */
class CcdEventTestSupportCoverageTest {

  enum State { Open, Closed }

  record CaseData(String value) {
  }

  private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
  private final ResolvedConfigRegistry registry = mock(ResolvedConfigRegistry.class);
  private final MockMvc mvc = mock(MockMvc.class);
  private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
  private final TestActors actors = new TestActors();
  private final TestDocuments documents = new TestDocuments();
  @SuppressWarnings("unchecked")
  private final ResolvedCCDConfig<CaseData, State, ?> config = mock(ResolvedCCDConfig.class);

  private CcdEventTestSupport<CaseData, State> support;

  @BeforeEach
  @SuppressWarnings({"rawtypes", "unchecked"})
  void setUp() {
    doReturn(CaseData.class).when(config).getCaseClass();
    doReturn(State.class).when(config).getStateClass();
    when(config.getCaseType()).thenReturn("CT");
    when(config.getJurId()).thenReturn("JUR");
    doReturn(config).when(registry).getRequired("CT");
    doReturn(List.of(config)).when(registry).getAll();
    support = new CcdEventTestSupport<>(
        CaseData.class, State.class, registry, mvc, jdbc, mapper, actors, documents);
  }

  @Test
  void caseTypeSelectionAndDocumentsHelpers() {
    assertThat(support.caseType()).isNotNull();
    assertThat(support.documents()).isSameAs(documents);
    assertThat(support.forCaseType("CT")).isNotNull();

    doReturn(String.class).when(config).getCaseClass();
    assertThatThrownBy(() -> support.forCaseType("CT"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("different case or state types");

    doReturn(CaseData.class).when(config).getCaseClass();
    doReturn(List.of(config, config)).when(registry).getAll();
    assertThatThrownBy(support::caseType)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Expected one case type");
  }

  @Test
  void seedWithExplicitReferenceAndHistoryAndViewAsActor() throws Exception {
    when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
    when(jdbc.queryForList(contains("order by ce.id"), eq(42L))).thenReturn(List.of(
        Map.of("id", 1L, "event_id", "evt", "version", 1, "case_revision", 1L,
            "user_id", "u", "summary", "s", "description", "d")));
    stubGetCaseView("{}");

    var actor = support.registerActor("Ann", "Other", "caseworker");
    support.caseType().seed(99L, State.Open, new CaseData("seeded"));
    assertThat(support.history(42L)).singleElement().satisfies(audit -> {
      assertThat(audit.eventId()).isEqualTo("evt");
      assertThat(audit.userId()).isEqualTo("u");
    });
    assertThat(support.view(42L, actor)).isEqualTo(new CaseData(null));
  }

  @Test
  @SuppressWarnings({"rawtypes", "unchecked"})
  void externalEventWithoutStartHandlerCoversDrivingLambdasAndOutcomeOfFailed() throws Exception {
    Event event = mock(Event.class);
    when(event.isExternal()).thenReturn(true);
    when(event.hasStartHandler()).thenReturn(false);
    doReturn(Set.of(State.Open)).when(event).getPreState();
    when(event.getName()).thenReturn("wave");
    doReturn(event).when(registry).getRequiredEvent("CT", "wave");
    stubStoredCase(7L, State.Open, "{}");
    stubHttp(500, "nope");

    ExternalEvent<Object, Object> external = support.caseType().external(7L, "wave");
    assertThatThrownBy(external::start)
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("has no start handler");
    assertThatThrownBy(() -> external.withClientContext("ctx").submit("payload"))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("client context");

    ExternalOutcome failed = external.submit("payload");
    assertThat(failed.status()).isEqualTo(500);
    assertThat(failed.body()).isEqualTo("nope");
    assertThat(failed.changes()).isEmpty();
  }

  @Test
  @SuppressWarnings({"rawtypes", "unchecked"})
  void externalRejectsNonExternalAndMismatchedTypedIds() {
    Event event = mock(Event.class);
    when(event.isExternal()).thenReturn(false);
    doReturn(event).when(registry).getRequiredEvent("CT", "internal");
    assertThatThrownBy(() -> support.caseType().external(1L, "internal"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("not an external event");

    when(event.isExternal()).thenReturn(true);
    doReturn(String.class).when(event).getSubmitType();
    doReturn(null).when(event).getStartType();
    doReturn(event).when(registry).getRequiredEvent("CT", "typed");
    ExternalEventId<Integer, Integer> wrong = ExternalEventId.of("typed", Integer.class, Integer.class);
    assertThatThrownBy(() -> support.caseType().external(1L, wrong))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("not registered as");
  }

  @Test
  void acceptedAndRejectedAccessorsAndDescribeViaReflection() throws Exception {
    CaseDetails details = new CaseDetails();
    details.setData(Map.of("value", mapper.valueToTree("ok")));
    DecentralisedCaseDetails wrapped = new DecentralisedCaseDetails();
    wrapped.setCaseDetails(details);
    DecentralisedSubmitEventResponse acceptedResponse = new DecentralisedSubmitEventResponse();
    acceptedResponse.setCaseDetails(wrapped);
    DecentralisedSubmitEventResponse rejectedResponse = new DecentralisedSubmitEventResponse();
    rejectedResponse.setErrors(List.of("bad"));
    JsonNode raw = mapper.readTree("{\"value\":\"stored\"}");
    var snapshot = new CcdEventTestSupport.CaseSnapshot(
        raw, 2, 3L, "Open", TestClassification.PUBLIC, Map.of("k", "v"));
    var audit = new CcdEventTestSupport.Audit(9L, "evt", 2, 3L, "user", "sum", "desc");

    var accepted = newAccepted(acceptedResponse, new CaseData("ok"), snapshot, audit);
    assertThat(accepted.snapshot()).isSameAs(snapshot);
    assertThat(accepted.describe()).isEqualTo("an accepted submission");

    var rejected = newRejected(rejectedResponse, snapshot);
    assertThat(rejected.rawData()).isEqualTo(raw);
    assertThat(rejected.classification()).isEqualTo(TestClassification.PUBLIC);
    assertThat(rejected.supplementaryData()).containsEntry("k", "v");
    assertThat(rejected.snapshot()).isSameAs(snapshot);
    assertThat(rejected.describe()).isEqualTo("errors [bad]");

    var creationRejected = newCreationRejected(rejectedResponse);
    assertThat(creationRejected.describe()).isEqualTo("errors [bad]");
  }

  @Test
  @SuppressWarnings({"rawtypes", "unchecked"})
  void startedPayloadAndWarningsCoverErrorBranches() throws Exception {
    Event event = mock(Event.class);
    when(event.isExternal()).thenReturn(true);
    doReturn(null).when(event).getStartType();
    doReturn(event).when(registry).getRequiredEvent("CT", "ext");

    ObjectNode response = mapper.createObjectNode();
    response.set("data", mapper.createObjectNode().put("value", "x"));
    response.set("errors", mapper.createArrayNode());
    response.set("warnings", mapper.createArrayNode().add("warn"));
    var started = newStarted(response, "ext");
    assertThat(started.warnings()).containsExactly("warn");
    assertThatThrownBy(started::payload)
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("sends its frontend no payload");

    doReturn(Greeting.class).when(event).getStartType();
    assertThatThrownBy(started::payload)
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("did not start with a payload");

    ObjectNode withBadPayload = mapper.createObjectNode();
    withBadPayload.set("data", mapper.createObjectNode()
        .put(DecentralisedConfigBuilder.PAYLOAD_FIELD, "{not-json"));
    withBadPayload.set("errors", mapper.createArrayNode());
    withBadPayload.set("warnings", mapper.createArrayNode());
    var bad = newStarted(withBadPayload, "ext");
    assertThatThrownBy(bad::payload)
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("payload is not a");
  }

  @Test
  void seedBuilderExposesReferenceFluentApi() {
    doNothing().when(jdbc).execute(anyString());
    when(jdbc.queryForObject(contains("nextval"), eq(Long.class))).thenReturn(11L);
    when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

    long allocated = support.caseType().seedCase(State.Open, new CaseData("x"))
        .reference(55L)
        .insert();
    assertThat(allocated).isEqualTo(55L);
  }

  private void stubStoredCase(long reference, State state, String dataJson) {
    when(jdbc.queryForMap(contains("from ccd.case_data where reference = ?"), eq(reference)))
        .thenReturn(row(
            "id", reference,
            "version", 1,
            "case_revision", 0L,
            "state", state.name(),
            "data", dataJson,
            "supplementary_data", null,
            "security_classification", "PUBLIC",
            "created_date", null,
            "last_modified", null,
            "last_state_modified_date", null,
            "resolved_ttl", null,
            "classification", "PUBLIC"));
  }

  private void stubGetCaseView(String caseDataJson) throws Exception {
    stubHttp(200, "[{\"case_details\":{\"case_data\":" + caseDataJson
        + ",\"jurisdiction\":\"JUR\",\"state\":\"Open\",\"security_classification\":\"PUBLIC\"}}]");
  }

  private void stubHttp(int status, String body) throws Exception {
    ResultActions actions = mock(ResultActions.class);
    MvcResult result = mock(MvcResult.class);
    MockHttpServletResponse response = new MockHttpServletResponse();
    response.setStatus(status);
    response.getWriter().write(body);
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ccd-persistence/cases");
    when(mvc.perform(any())).thenReturn(actions);
    when(actions.andReturn()).thenReturn(result);
    when(result.getResponse()).thenReturn(response);
    when(result.getRequest()).thenReturn(request);
  }

  private static Map<String, Object> row(Object... keyValues) {
    Map<String, Object> map = new HashMap<>();
    for (int i = 0; i < keyValues.length; i += 2) {
      map.put((String) keyValues[i], keyValues[i + 1]);
    }
    return map;
  }

  private CcdEventTestSupport<CaseData, State>.Accepted newAccepted(
      DecentralisedSubmitEventResponse response,
      CaseData projected,
      CcdEventTestSupport.CaseSnapshot snapshot,
      CcdEventTestSupport.Audit audit) throws Exception {
    Constructor<?> ctor = CcdEventTestSupport.Accepted.class.getDeclaredConstructor(
        CcdEventTestSupport.class,
        DecentralisedSubmitEventResponse.class,
        Object.class,
        CcdEventTestSupport.CaseSnapshot.class,
        CcdEventTestSupport.Audit.class);
    ctor.setAccessible(true);
    return (CcdEventTestSupport<CaseData, State>.Accepted)
        ctor.newInstance(support, response, projected, snapshot, audit);
  }

  private CcdEventTestSupport<CaseData, State>.Rejected newRejected(
      DecentralisedSubmitEventResponse response,
      CcdEventTestSupport.CaseSnapshot snapshot) throws Exception {
    Constructor<?> ctor = CcdEventTestSupport.Rejected.class.getDeclaredConstructor(
        CcdEventTestSupport.class,
        DecentralisedSubmitEventResponse.class,
        CcdEventTestSupport.CaseSnapshot.class);
    ctor.setAccessible(true);
    return (CcdEventTestSupport<CaseData, State>.Rejected) ctor.newInstance(support, response, snapshot);
  }

  private CcdEventTestSupport<CaseData, State>.CreationRejected newCreationRejected(
      DecentralisedSubmitEventResponse response) throws Exception {
    Constructor<?> ctor = CcdEventTestSupport.CreationRejected.class.getDeclaredConstructor(
        CcdEventTestSupport.class, DecentralisedSubmitEventResponse.class);
    ctor.setAccessible(true);
    return (CcdEventTestSupport<CaseData, State>.CreationRejected) ctor.newInstance(support, response);
  }

  private CcdEventTestSupport<CaseData, State>.Started newStarted(JsonNode response, String eventId)
      throws Exception {
    Constructor<?> ctor = CcdEventTestSupport.Started.class.getDeclaredConstructor(
        CcdEventTestSupport.class,
        JsonNode.class,
        CcdEventTestSupport.CaseType.class,
        long.class,
        String.class,
        String.class,
        long.class);
    ctor.setAccessible(true);
    return (CcdEventTestSupport<CaseData, State>.Started) ctor.newInstance(
        support, response, support.caseType(), 1L, eventId, TestIdamService.DEFAULT_TOKEN, 0L);
  }

  record Greeting(String text) {
  }
}
