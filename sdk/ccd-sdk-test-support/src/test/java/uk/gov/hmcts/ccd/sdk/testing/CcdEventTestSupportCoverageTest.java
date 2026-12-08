package uk.gov.hmcts.ccd.sdk.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.ServletException;
import java.lang.reflect.Constructor;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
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

  private static final ObjectMapper WIRE = JsonMapper.builder()
      .findAndAddModules()
      .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
      .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
      .build();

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
    doNothing().when(jdbc).execute(anyString());
    when(jdbc.queryForObject(contains("nextval"), eq(Long.class))).thenReturn(9000000000000001L);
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
  @SuppressWarnings({"rawtypes", "unchecked"})
  void checkAllowedStateRejectsInvalidCreationAndUnavailableEvent() {
    Event create = mock(Event.class);
    doReturn(Set.of(State.Open)).when(create).getPreState();
    doReturn(Set.of(State.Open)).when(create).getPostState();
    when(create.getName()).thenReturn("create");
    doReturn(create).when(registry).getRequiredEvent("CT", "create");

    assertThatThrownBy(() -> support.caseType()
        .create("create", State.Open, new CaseData("x")).submit())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("not a creation event");

    Event update = mock(Event.class);
    doReturn(Set.of(State.Closed)).when(update).getPreState();
    when(update.getName()).thenReturn("update");
    doReturn(update).when(registry).getRequiredEvent("CT", "update");
    stubStoredCase(5L, State.Open, "{}");

    assertThatThrownBy(() -> support.caseType().event(5L, "update", new CaseData("x")).submit())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("unavailable in state Open");
  }

  @Test
  @SuppressWarnings({"rawtypes", "unchecked"})
  void createAndEventExpectationHelpersCoverMismatchAndActorPaths() throws Exception {
    Event create = mock(Event.class);
    doReturn(Set.of()).when(create).getPreState();
    doReturn(Set.of(State.Open)).when(create).getPostState();
    when(create.getName()).thenReturn("create");
    doReturn(create).when(registry).getRequiredEvent("CT", "create");

    var actor = support.registerActor("Ann", "Other", "caseworker");
    UUID key = UUID.randomUUID();
    stubHttp(503, "down");
    var failedCreate = support.caseType().create("create", State.Open, new CaseData("x"))
        .as(actor)
        .withIdempotencyKey(key)
        .submitExpectingFailure(503);
    assertThat(failedCreate.status()).isEqualTo(503);
    assertThat(failedCreate.snapshot()).isNull();
    assertThat(failedCreate.body()).isEqualTo("down");

    stubAcceptedCreate();
    assertThat(support.caseType().create("create", State.Open, new CaseData("x"))
        .submitExpectingSuccess().projectedCase()).isEqualTo(new CaseData("created"));
    assertThatThrownBy(() -> support.caseType().create("create", State.Open, new CaseData("x"))
        .submitExpectingFailure(503))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("fail with HTTP 503");
    assertThatThrownBy(() -> support.caseType().create("create", State.Open, new CaseData("x"))
        .submitExpectingErrors())
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("validation errors");

    stubHttp(200, "{\"errors\":[\"bad\"],\"case_details\":null}");
    assertThat(support.caseType().create("create", State.Open, new CaseData("x"))
        .submitExpectingErrors().errors()).containsExactly("bad");
    assertThatThrownBy(() -> support.caseType().create("create", State.Open, new CaseData("x"))
        .submitExpectingSuccess())
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("Expected created case");

    Event update = mock(Event.class);
    doReturn(Set.of(State.Open)).when(update).getPreState();
    when(update.getName()).thenReturn("update");
    doReturn(update).when(registry).getRequiredEvent("CT", "update");
    stubStoredCase(8L, State.Open, "{\"value\":\"a\"}");
    stubHttp(409, "conflict");
    var submission = support.caseType().event(8L, "update", new CaseData("b"));
    assertThat(submission.reference()).isEqualTo(8L);
    assertThat(submission.submitExpectingFailure(409).status()).isEqualTo(409);

    stubRejectedUpdate();
    assertThat(support.caseType().event(8L, "update", new CaseData("b"))
        .submitExpectingErrors().errors()).containsExactly("bad");
    assertThatThrownBy(() -> support.caseType().event(8L, "update", new CaseData("b"))
        .submitExpectingFailure(409))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("fail with HTTP 409");

    stubAcceptedUpdate();
    assertThatThrownBy(() -> support.caseType().event(8L, "update", new CaseData("b"))
        .submitExpectingErrors())
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("validation errors");
  }

  @Test
  @SuppressWarnings({"rawtypes", "unchecked"})
  void externalSubmitWithStartErrorsCoversDrivingLambda() throws Exception {
    Event event = mock(Event.class);
    when(event.isExternal()).thenReturn(true);
    when(event.hasStartHandler()).thenReturn(true);
    doReturn(Set.of(State.Open)).when(event).getPreState();
    doReturn(String.class).when(event).getSubmitType();
    doReturn(Greeting.class).when(event).getStartType();
    when(event.getName()).thenReturn("greet");
    doReturn(event).when(registry).getRequiredEvent("CT", "greet");
    stubStoredCase(4L, State.Open, "{\"value\":\"a\"}");
    stubHttpSequence(
        caseViewBody("{\"value\":\"a\"}"),
        """
        {"data":{"value":"a"},"errors":["blocked"],"warnings":[]}
        """);

    ExternalEvent<Object, Object> external = support.caseType().external(4L, "greet");
    assertThat(external.startExpectingRejection()).containsExactly("blocked");
    // start() then submit: view + about-to-start (errors) again on submit
    stubHttpSequence(
        caseViewBody("{\"value\":\"a\"}"),
        """
        {"data":{"value":"a"},"errors":["blocked"],"warnings":[]}
        """);
    assertThatThrownBy(() -> external.submit("payload"))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("to start");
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
  @SuppressWarnings({"rawtypes", "unchecked"})
  void startExpectingSuccessRejectsErrors() throws Exception {
    Event event = mock(Event.class);
    doReturn(Set.of(State.Open)).when(event).getPreState();
    when(event.getName()).thenReturn("start");
    doReturn(event).when(registry).getRequiredEvent("CT", "start");
    stubStoredCase(3L, State.Open, "{\"value\":\"a\"}");
    stubHttpSequence(
        caseViewBody("{\"value\":\"a\"}"),
        """
        {"data":{"value":"a"},"errors":["no"],"warnings":[]}
        """);

    assertThatThrownBy(() -> support.caseType().start(3L, "start").startExpectingSuccess())
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("to start");
  }

  @Test
  void sendUnwrapsServletExceptionsAndRejectsNonSuccess() throws Exception {
    doThrow(new ServletException(new IllegalArgumentException("runtime"))).when(mvc).perform(any());
    assertThatThrownBy(() -> support.view(1L))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("runtime");

    doThrow(new ServletException(new Exception("checked"))).when(mvc).perform(any());
    assertThatThrownBy(() -> support.view(1L))
        .isInstanceOf(IllegalStateException.class)
        .hasCauseInstanceOf(ServletException.class);

    doThrow(new java.io.IOException("io")).when(mvc).perform(any());
    assertThatThrownBy(() -> support.view(1L))
        .isInstanceOf(IllegalStateException.class)
        .hasCauseInstanceOf(java.io.IOException.class);
  }

  @Test
  void jsonAndFromJsonSurfaceMapperFailures() throws Exception {
    ObjectMapper failing = mock(ObjectMapper.class);
    support = new CcdEventTestSupport<>(
        CaseData.class, State.class, registry, mvc, jdbc, failing, actors, documents);
    when(failing.writeValueAsString(any())).thenThrow(new JsonProcessingException("nope") {});
    when(failing.readTree(anyString())).thenThrow(new JsonProcessingException("bad") {});
    when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

    assertThatThrownBy(() -> support.caseType().seedCase(State.Open, new CaseData("x")).reference(1L).insert())
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Cannot serialise");
    when(jdbc.queryForMap(anyString(), eq(1L))).thenReturn(row(
        "data", "{", "version", 1, "case_revision", 0L, "state", "Open",
        "classification", "PUBLIC", "supplementary_data", null));
    assertThatThrownBy(() -> support.caseType().snapshot(1L))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Cannot read stored case data");
  }

  @Test
  void seedBuilderExposesReferenceFluentApi() {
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
    stubHttp(200, caseViewBody(caseDataJson));
  }

  private static String caseViewBody(String caseDataJson) {
    return "[{\"case_details\":{\"case_data\":" + caseDataJson
        + ",\"jurisdiction\":\"JUR\",\"state\":\"Open\",\"security_classification\":\"PUBLIC\"}}]";
  }

  private void stubAcceptedCreate() throws Exception {
    when(jdbc.queryForMap(contains("idempotency_key"), anyLong(), any()))
        .thenReturn(row("id", 1L, "event_id", "create", "version", 1, "case_revision", 1L,
            "user_id", "u", "summary", null, "description", null));
    when(jdbc.queryForMap(contains("select data::text"), anyLong()))
        .thenReturn(row("data", "{\"value\":\"created\"}", "version", 1, "case_revision", 1L,
            "state", "Open", "classification", "PUBLIC", "supplementary_data", null));
    stubHttp(200, acceptedBody("created"));
  }

  private void stubAcceptedUpdate() throws Exception {
    when(jdbc.queryForMap(contains("idempotency_key"), anyLong(), any()))
        .thenReturn(row("id", 2L, "event_id", "update", "version", 1, "case_revision", 1L,
            "user_id", "u", "summary", null, "description", null));
    when(jdbc.queryForMap(contains("select data::text"), anyLong()))
        .thenReturn(row("data", "{\"value\":\"a\"}", "version", 1, "case_revision", 1L,
            "state", "Open", "classification", "PUBLIC", "supplementary_data", null));
    stubHttp(200, acceptedBody("a"));
  }

  private void stubRejectedUpdate() throws Exception {
    when(jdbc.queryForMap(contains("select data::text"), anyLong()))
        .thenReturn(row("data", "{\"value\":\"a\"}", "version", 1, "case_revision", 0L,
            "state", "Open", "classification", "PUBLIC", "supplementary_data", null));
    stubHttp(200, "{\"errors\":[\"bad\"],\"case_details\":null}");
  }

  private String acceptedBody(String value) throws JsonProcessingException {
    CaseDetails details = new CaseDetails();
    Map<String, JsonNode> data = new HashMap<>();
    data.put("value", mapper.valueToTree(value));
    details.setData(data);
    DecentralisedCaseDetails wrapped = new DecentralisedCaseDetails();
    wrapped.setCaseDetails(details);
    DecentralisedSubmitEventResponse response = new DecentralisedSubmitEventResponse();
    response.setCaseDetails(wrapped);
    return WIRE.writeValueAsString(response);
  }

  private void stubHttp(int status, String body) throws Exception {
    ResultActions actions = httpActions(status, body);
    when(mvc.perform(any())).thenReturn(actions);
  }

  private void stubHttpSequence(String firstBody, String secondBody) throws Exception {
    ResultActions first = httpActions(200, firstBody);
    ResultActions second = httpActions(200, secondBody);
    when(mvc.perform(any())).thenReturn(first, second);
  }

  private static ResultActions httpActions(int status, String body) throws Exception {
    ResultActions actions = mock(ResultActions.class);
    MvcResult result = mock(MvcResult.class);
    MockHttpServletResponse response = new MockHttpServletResponse();
    response.setStatus(status);
    response.getWriter().write(body);
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ccd-persistence/cases");
    org.mockito.Mockito.doReturn(result).when(actions).andReturn();
    org.mockito.Mockito.doReturn(response).when(result).getResponse();
    org.mockito.Mockito.doReturn(request).when(result).getRequest();
    return actions;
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
