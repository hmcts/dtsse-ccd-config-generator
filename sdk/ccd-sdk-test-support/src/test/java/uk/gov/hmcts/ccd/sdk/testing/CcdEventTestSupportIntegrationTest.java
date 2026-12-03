package uk.gov.hmcts.ccd.sdk.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.fasterxml.jackson.databind.node.NullNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.DispatcherServletAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.filter.OncePerRequestFilter;
import uk.gov.hmcts.ccd.sdk.CCDDefinitionGenerator;
import uk.gov.hmcts.ccd.sdk.CaseView;
import uk.gov.hmcts.ccd.sdk.CaseViewRequest;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.api.CCDConfig;
import uk.gov.hmcts.ccd.sdk.api.DecentralisedConfigBuilder;
import uk.gov.hmcts.ccd.sdk.api.HasRole;
import uk.gov.hmcts.ccd.sdk.api.callback.AboutToStartOrSubmitResponse;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalEventId;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalStartResponse;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalSubmitResponse;
import uk.gov.hmcts.ccd.sdk.config.DecentralisedFlywayAutoConfiguration;
import uk.gov.hmcts.ccd.sdk.runtime.CcdCallbackExecutor;
import uk.gov.hmcts.reform.authorisation.exceptions.InvalidTokenException;
import uk.gov.hmcts.reform.authorisation.filters.ServiceAuthFilter;
import uk.gov.hmcts.reform.authorisation.validators.AuthTokenValidator;
import uk.gov.hmcts.reform.ccd.client.model.CallbackRequest;
import uk.gov.hmcts.reform.ccd.client.model.Classification;

@SpringBootTest(classes = CcdEventTestSupportIntegrationTest.TestApplication.class)
@CcdSdkPostgresTest
class CcdEventTestSupportIntegrationTest {

  private static final String CASE_TYPE = "TestCase";

  @Autowired
  private CcdEventTestSupport<TestCase, TestState> events;

  @Autowired
  private JdbcTemplate jdbc;

  @Autowired
  private AuthTokenValidator serviceTokens;

  @Autowired
  private CcdCallbackExecutor callbacks;

  @Test
  void decentralisedEventWritesAuditWithoutChangingBlob() {
    var cases = events.caseType();
    long reference = events.seed(TestState.Open, new TestCase("original"));
    var before = cases.rawData(reference);

    var result = cases.event(reference, "readOnly", new TestCase("submitted")).submitExpectingSuccess();

    assertThat(result.rawData()).isEqualTo(before);
    assertThat(result.projectedCase().value()).isEqualTo("original");
    assertThat(result.storedData().value()).isEqualTo("original");
    assertThat(result.audit().eventId()).isEqualTo("readOnly");
    assertThat(result.audit().revision()).isEqualTo(1);
    assertThat(result.caseRevision()).isEqualTo(1);
    assertThat(result.blobVersion()).isEqualTo(1);
  }

  @Test
  void legacyCallbackEventPersistsItsData() {
    var cases = events.forCaseType(CASE_TYPE);
    long reference = cases.seed(TestState.Open, new TestCase("original"));
    var dates = jdbc.queryForMap("""
        select created_date, last_modified, last_state_modified_date
        from ccd.case_data where reference = ?
        """, reference);

    var result = cases.event(reference, "legacy", new TestCase("submitted")).submitExpectingSuccess();

    assertThat(dates).doesNotContainValue(null);
    assertThat(result.storedData().value()).isEqualTo("from callback");
    assertThat(result.audit().eventId()).isEqualTo("legacy");
  }

  @Test
  void validationErrorDoesNotWriteAnAuditEvent() {
    var cases = events.forCaseType(CASE_TYPE);
    long reference = cases.seed(TestState.Open, new TestCase("original"));

    var result = cases.event(reference, "reject", new TestCase("submitted")).submitExpectingErrors();

    assertThat(result.errors()).containsExactly("invalid");
    assertThat(result.storedData().value()).isEqualTo("original");
    assertThat(result.state()).isEqualTo(TestState.Open);
  }

  @Test
  void duplicateSubmissionReplaysExistingAuditEvent() {
    var cases = events.forCaseType(CASE_TYPE);
    long reference = cases.seed(TestState.Open, new TestCase("original"));
    UUID key = UUID.randomUUID();

    var first = cases.event(reference, "readOnly", new TestCase("submitted"))
        .withIdempotencyKey(key).submitExpectingSuccess();
    var replayed = cases.event(reference, "readOnly", new TestCase("submitted"))
        .withIdempotencyKey(key).submitExpectingSuccess();

    assertThat(replayed.audit().id()).isEqualTo(first.audit().id());
    assertThat(replayed.audit().revision()).isEqualTo(1);
  }

  @Test
  void concurrentEventAcceptsAnOlderStartRevision() {
    var cases = events.forCaseType(CASE_TYPE);
    long reference = cases.seed(TestState.Open, new TestCase("original"));
    cases.event(reference, "readOnly", new TestCase("submitted")).submitExpectingSuccess();

    var later = cases.event(reference, "readOnly", new TestCase("submitted"))
        .atRevision(0).submitExpectingSuccess();

    assertThat(later.audit().revision()).isEqualTo(2);
    assertThat(later.storedData().value()).isEqualTo("original");
    assertThat(later.caseRevision()).isEqualTo(2);
    assertThat(later.blobVersion()).isEqualTo(1);
  }

  @Test
  void seedSupportsCaseMetadata() {
    var cases = events.forCaseType(CASE_TYPE);
    long reference = cases.seedCase(TestState.Open, new TestCase("original"))
        .supplementaryData(Map.of("source", "test"))
        .classification(TestClassification.PRIVATE)
        .ttl(LocalDate.of(2027, 1, 1))
        .insert();

    var row = jdbc.queryForMap("""
        select supplementary_data::text as supplementary_data,
               security_classification::text as classification, resolved_ttl
        from ccd.case_data where reference = ?
        """, reference);
    assertThat(row.get("supplementary_data").toString()).contains("source", "test");
    assertThat(row.get("classification")).isEqualTo("PRIVATE");
    assertThat(row.get("resolved_ttl").toString()).isEqualTo("2027-01-01");
  }

  @Test
  void createEventWritesCaseAndHistory() {
    var cases = events.forCaseType(CASE_TYPE);
    var request = cases.create("create", TestState.Open, new TestCase("submitted"));

    var created = request.submitExpectingSuccess();

    assertThat(request.reference()).isBetween(1000000000000000L, 9999999999999999L);
    assertThat(created.audit().eventId()).isEqualTo("create");
    assertThat(created.storedData().value()).isEqualTo("created");
    assertThat(created.caseRevision()).isEqualTo(1);
  }

  @Test
  void rejectedCreationHasNoStoredCase() {
    var request = events.create("createReject", TestState.Open, new TestCase("submitted"));

    var rejected = request.submitExpectingErrors();

    assertThat(rejected.errors()).containsExactly("cannot create");
    assertThat(jdbc.queryForObject("select count(*) from ccd.case_data where reference = ?",
        Long.class, request.reference())).isZero();
  }

  @Test
  void registeredActorIsUsedForAudit() {
    var cases = events.forCaseType(CASE_TYPE);
    long reference = cases.seed(TestState.Open, new TestCase("original"));
    var actor = events.registerActor(new ActorDetails(
        "actor-123", "actor@example.com", "Example", "Actor", List.of("caseworker")));

    var result = cases.event(reference, "readOnly", new TestCase("submitted"))
        .as(actor).submitExpectingSuccess();

    assertThat(result.audit().userId()).isEqualTo("actor-123");
  }

  @Test
  void submissionPassesThroughTheApplicationsFiltersAsTheActor() {
    long reference = events.seed(TestState.Open, new TestCase("original"));
    var actor = events.registerActor(new ActorDetails(
        "actor-456", "judge@example.com", "Example", "Judge", List.of("caseworker")));

    var result = events.event(reference, "whoAmI", new TestCase("submitted"))
        .as(actor).submitExpectingSuccess();

    assertThat(result.confirmationHeader()).isEqualTo(actor.authorisation());
  }

  @Test
  void startRunsTheStartHandlerAsTheActor() {
    long reference = events.seed(TestState.Open, new TestCase("original"));
    var actor = events.registerActor(new ActorDetails(
        "actor-789", "judge@example.com", "Example", "Judge", List.of("caseworker")));

    var started = events.start(reference, "whoAmI").as(actor).startExpectingSuccess();

    assertThat(started.caseData().value()).isEqualTo("original for " + actor.authorisation());
    assertThat(events.snapshot(reference).caseRevision()).isZero();
  }

  @Test
  void startedEventSubmitsAsTheSameActor() {
    long reference = events.seed(TestState.Open, new TestCase("original"));
    var actor = events.registerActor("Example", "Judge", "caseworker");

    var result = events.start(reference, "whoAmI").as(actor).startExpectingSuccess()
        .edit(unchanged -> { })
        .submitExpectingSuccess();

    assertThat(result.confirmationHeader()).isEqualTo(actor.authorisation());
    assertThat(result.audit().userId()).isEqualTo(actor.uid());
    assertThat(actor.details().email()).isEqualTo("example.judge@example.com");
  }

  @Test
  void startedEventSubmitsFromTheRevisionItWasStartedAt() {
    long reference = events.seed(TestState.Open, new TestCase("original"));
    var started = events.start(reference, "serial").startExpectingSuccess();
    events.event(reference, "readOnly", new TestCase("meanwhile")).submitExpectingSuccess();

    var failed = started.submitting(new TestCase("edited")).submitExpectingFailure(409);

    assertThat(failed.snapshot().caseRevision()).isEqualTo(1);
    assertThat(events.start(reference, "serial").startExpectingSuccess()
        .submitting(new TestCase("edited")).submitExpectingSuccess().audit().revision()).isEqualTo(2);
  }

  @Test
  void applicationErrorStatusIsAFailedSubmission() {
    long reference = events.seed(TestState.Open, new TestCase("original"));

    var failed = events.event(reference, "conflict", new TestCase("submitted")).submitExpectingFailure(409);

    assertThat(failed.body()).contains("already being changed");
    assertThat(failed.snapshot().caseRevision()).isZero();
    assertThatThrownBy(() -> events.event(reference, "conflict", new TestCase("submitted"))
        .submitExpectingSuccess())
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("returned HTTP 409");
  }

  @Test
  void acceptedResultListsTheRowsTheEventChanged() {
    jdbc.execute("create table if not exists public.audited_rows (id serial primary key, stored_value text)");
    jdbc.execute("drop trigger if exists ccd_audit_row_changes on public.audited_rows");
    jdbc.execute("call ccd.attach_case_event_auditing_v1('public.audited_rows')");
    long reference = events.seed(TestState.Open, new TestCase("original"));

    var result = events.event(reference, "writeRow", new TestCase("written")).submitExpectingSuccess();

    assertThat(result.changes("audited_rows")).singleElement().satisfies(change -> {
      assertThat(change.operation()).isEqualTo(CcdEventTestSupport.RowChange.Operation.INSERT);
      assertThat(change.oldValues()).isNull();
      assertThat(change.newValues().path("stored_value").asText()).isEqualTo("written");
    });
    assertThat(result.changed("audited_rows", AuditedRow.class)).isEqualTo(new AuditedRow("written"));
    assertThat(result.changes()).extracting(CcdEventTestSupport.RowChange::table)
        .containsExactly("audited_rows");
  }

  @Test
  void externalEventExchangesItsPayloadInsteadOfCaseData() {
    long reference = events.seed(TestState.Open, new TestCase("original"));
    ExternalEvent<Greeting, Reply> greet = events.external(reference, GREET);

    assertThat(greet.start()).isEqualTo(new Greeting("hello original"));

    var outcome = greet.submitExpectingSuccess(new Reply("hello back"));

    assertThat(outcome.status()).isEqualTo(200);
    assertThat(outcome.audit().description()).isEqualTo("Greeted by " + outcome.audit().userId());
    assertThat(outcome.audit().summary()).isEqualTo("hello back");
    assertThat(events.storedData(reference).value()).isEqualTo("original");
    assertThat(events.snapshot(reference).rawData().has(DecentralisedConfigBuilder.PAYLOAD_FIELD)).isFalse();
  }

  @Test
  void externalEventStartIsSentTheClientContext() {
    long reference = events.seed(TestState.Open, new TestCase("original"));
    // The context can say more than the handler reads.
    ExternalEvent<Greeting, Reply> greet = events.external(reference, GREET)
        .withClientContext(new Visit("Sam", "42"));

    assertThat(greet.start()).isEqualTo(new Greeting("hello Sam"));
    assertThat(greet.submitExpectingSuccess(new Reply("hello back")).audit().summary()).isEqualTo("hello back");
  }

  @Test
  void externalEventStartRejectsAClientContextItCannotRead() {
    long reference = events.seed(TestState.Open, new TestCase("original"));

    assertThat(events.external(reference, GREET).withClientContext(Map.of("name", List.of("Sam")))
        .startExpectingRejection()).containsExactly("The client context is not a valid Addressee");
  }

  @Test
  void externalEventStartReadsTheClientContextHoweverCcdPassesItOn() {
    long reference = events.seed(TestState.Open, new TestCase("original"));
    String json = "{\"name\":\"Sam\"}";
    String base64 = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));

    // Plain as a service's frontend sends it, and base64 as XUI does, which may come in brackets.
    for (String header : List.of(json, base64, "[" + base64 + "]")) {
      assertThat(startedWithHeader(reference, header).getData().toString()).as(header).contains("hello Sam");
    }
    for (String unreadable : List.of("not json", "[" + json + "]", "[\"Sam\"]")) {
      assertThat(startedWithHeader(reference, unreadable).getErrors()).as(unreadable)
          .containsExactly("The client context is not a valid Addressee");
    }
  }

  private AboutToStartOrSubmitResponse<?, ?> startedWithHeader(long reference, String header) {
    return callbacks.aboutToStart(CallbackRequest.builder()
        .eventId(GREET.id())
        .caseDetails(uk.gov.hmcts.reform.ccd.client.model.CaseDetails.builder()
            .id(reference).caseTypeId(CASE_TYPE).data(Map.of()).build())
        .build(), CcdEventTestSupport.DEFAULT_AUTHORISATION, header);
  }

  @Test
  void decentralisedEventStartReadsTheClientContext() {
    long reference = events.seed(TestState.Open, new TestCase("original"));

    assertThat(events.start(reference, "address").withClientContext(new Visit("Sam", "42")).startExpectingSuccess()
        .rawData().path("value").asText()).isEqualTo("Sam");
    assertThat(events.start(reference, "address").startExpectingSuccess().rawData().path("value").asText())
        .isEqualTo("original");
  }

  @Test
  void externalEventWithoutAStartRefusesAClientContext() {
    long reference = events.seed(TestState.Open, new TestCase("original"));

    assertThatThrownBy(() -> events.external(reference, WAVE).withClientContext(new Addressee("Sam"))
        .submit(new Reply("hello")))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("no start handler to send a client context");
  }

  @Test
  void viewShowsTheCaseAsTheApplicationsCaseViewDoes() {
    long reference = events.seed(TestState.Open, new TestCase("stored"));

    assertThat(events.view(reference).value()).isEqualTo("as viewed");
    assertThat(events.storedData(reference).value()).isEqualTo("stored");
  }

  @Test
  void externalEventHandlersCanRefuseToStartOrAcceptASubmission() {
    long grumpy = events.seed(TestState.Open, new TestCase("grumpy"));
    long reference = events.seed(TestState.Open, new TestCase("original"));

    assertThat(events.external(grumpy, GREET).startExpectingRejection()).containsExactly("Not today");
    var rejected = events.external(reference, GREET).submitExpectingRejection(new Reply(" "));

    assertThat(rejected.errors()).containsExactly("Say something");
    assertThat(events.snapshot(reference).caseRevision()).isZero();
  }

  @Test
  void externalEventRejectsASubmissionWithoutAUsablePayload() {
    long reference = events.seed(TestState.Open, new TestCase("original"));
    ExternalEvent<Object, Object> greet = events.external(reference, "ext:greet");

    for (Object unusable : new Object[] {null, NullNode.getInstance(), List.of(1, 2)}) {
      assertThat(greet.submitExpectingRejection(unusable).errors()).singleElement().asString()
          .contains("ext:greet");
    }

    assertThat(events.snapshot(reference).caseRevision()).isZero();
  }

  @Test
  void externalEventIsDrivenOnlyByTheContractItWasRegisteredWith() {
    long reference = events.seed(TestState.Open, new TestCase("original"));

    assertThatThrownBy(() -> events.external(reference,
        ExternalEventId.of("ext:greet", Reply.class, Greeting.class)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void startWithoutAnActorUsesTheDefaultUser() {
    long reference = events.seed(TestState.Open, new TestCase("original"));

    var started = events.start(reference, "whoAmI").startExpectingSuccess();

    assertThat(started.caseData().value())
        .isEqualTo("original for " + CcdEventTestSupport.DEFAULT_AUTHORISATION);
  }

  @Test
  void onlyTheHelpersServiceTokenBypassesTheApplicationsValidator() {
    assertThat(serviceTokens.getServiceName(CcdEventTestSupport.SERVICE_AUTHORISATION)).isEqualTo("ccd_data");
    assertThatThrownBy(() -> serviceTokens.getServiceName("Bearer another-service"))
        .isInstanceOf(InvalidTokenException.class);
  }

  @Test
  void rejectsEventOutsideItsAllowedPreStates() {
    long reference = events.seed(TestState.Closed, new TestCase("closed"));

    assertThatThrownBy(() -> events.event(reference, "openOnly", new TestCase("submitted"))
        .submitExpectingSuccess())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("unavailable in state Closed");
    assertThat(jdbc.queryForObject("select count(*) from ccd.case_event where case_data_id = ?",
        Long.class, reference)).isZero();
  }

  @Test
  void acceptedResultExposesMetadataWithoutRuntimeDto() {
    long reference = events.seedCase(TestState.Open, new TestCase("original"))
        .supplementaryData(Map.of("source", "fixture"))
        .insert();

    var result = events.event(reference, "metadata", new TestCase("submitted"))
        .submitExpectingSuccess();

    assertThat(result.errors()).isEmpty();
    assertThat(result.warnings()).containsExactly("check");
    assertThat(result.confirmationHeader()).isEqualTo("Done");
    assertThat(result.confirmationBody()).isEqualTo("Saved");
    assertThat(result.state()).isEqualTo(TestState.Closed);
    assertThat(result.classification()).isEqualTo(TestClassification.PRIVATE);
    assertThat(result.supplementaryData()).containsEntry("source", "fixture");
  }

  @Test
  void handlersAreGivenTheStateTheCaseWasInBeforeTheEvent() {
    long reference = events.seed(TestState.Open, new TestCase("original"));

    var started = events.start(reference, "priorState").startExpectingSuccess();
    var closed = started.edit(unchanged -> { }).submitExpectingSuccess();
    var again = events.event(reference, "priorState", new TestCase("submitted")).submitExpectingSuccess();

    assertThat(started.caseData().value()).isEqualTo("started in Open");
    assertThat(closed.confirmationHeader()).isEqualTo("was Open");
    assertThat(closed.state()).isEqualTo(TestState.Closed);
    assertThat(again.confirmationHeader()).isEqualTo("was Closed");
  }

  @Test
  void aStateTheEnumNoLongerHasIsGivenAsNoState() {
    long reference = events.seed(TestState.Open, new TestCase("original"));

    // A case can sit in a state since renamed or removed from the enum; its events must still run.
    var started = callbacks.aboutToStart(CallbackRequest.builder()
        .eventId("priorState")
        .caseDetails(uk.gov.hmcts.reform.ccd.client.model.CaseDetails.builder()
            .id(reference).caseTypeId(CASE_TYPE).state("Archived").data(Map.of("value", "original")).build())
        .build(), CcdEventTestSupport.DEFAULT_AUTHORISATION, null);

    assertThat(started.getErrors()).isNullOrEmpty();
    assertThat(started.getData()).isEqualTo(new TestCase("started in null"));
  }

  @Test
  void externalHandlersAreGivenTheStateTheCaseWasInBeforeTheEvent() {
    long reference = events.seed(TestState.Open, new TestCase("original"));
    var event = events.external(reference, PRIOR_STATE);

    assertThat(event.start()).isEqualTo(new Greeting("started in Open"));
    var outcome = event.submitExpectingSuccess(new Reply("hello"));

    assertThat(outcome.audit().summary()).isEqualTo("was Open");
    assertThat(outcome.audit().description()).isEqualTo("true");
  }

  @Test
  void creationHasNoPriorState() {
    var created = events.create("createPriorState", TestState.Open, new TestCase("submitted"))
        .submitExpectingSuccess();

    assertThat(created.confirmationHeader()).isEqualTo("was null");
    assertThat(created.state()).isEqualTo(TestState.Open);
  }

  record TestCase(String value) {
  }

  record Greeting(String text) {
  }

  static final ExternalEventId<Greeting, Reply> GREET = ExternalEventId.of("ext:greet", Greeting.class, Reply.class);

  // Has no start, so its frontend submits straight away.
  static final ExternalEventId<Void, Reply> WAVE = ExternalEventId.of("ext:wave", Reply.class);

  static final ExternalEventId<Greeting, Reply> PRIOR_STATE =
      ExternalEventId.of("ext:priorState", Greeting.class, Reply.class);

  record Reply(String text) {
  }

  record Addressee(String name) {
  }

  /** A frontend's context naming more than the greeting reads. */
  record Visit(String name, String orderId) {
  }

  record AuditedRow(String storedValue) {
  }

  enum TestState {
    Open,
    Closed
  }

  /** Stands in for an application filter that authenticates the caller from its token. */
  static final ThreadLocal<String> CURRENT_USER = new ThreadLocal<>();

  enum TestRole implements HasRole {
    User;

    @Override
    public String getRole() {
      return "caseworker";
    }

    @Override
    public String getCaseTypePermissions() {
      return "CRUD";
    }
  }

  @SpringBootConfiguration
  @ImportAutoConfiguration({
      DataSourceAutoConfiguration.class,
      JdbcTemplateAutoConfiguration.class,
      DataSourceTransactionManagerAutoConfiguration.class,
      TransactionAutoConfiguration.class,
      FlywayAutoConfiguration.class,
      DecentralisedFlywayAutoConfiguration.class,
      HttpMessageConvertersAutoConfiguration.class,
      DispatcherServletAutoConfiguration.class,
      WebMvcAutoConfiguration.class
  })
  static class TestApplication {

    /** Rejects every token, so only test support's shim lets its requests through. */
    @Bean
    AuthTokenValidator serviceTokenValidator() {
      return new AuthTokenValidator() {
        @Override
        public void validate(String token) {
          throw new InvalidTokenException("unknown service");
        }

        @Override
        public void validate(String token, List<String> roles) {
          throw new InvalidTokenException("unknown service");
        }

        @Override
        public String getServiceName(String token) {
          throw new InvalidTokenException("unknown service");
        }
      };
    }

    @Bean
    ServiceAuthFilter serviceAuthFilter(AuthTokenValidator validator) {
      return new ServiceAuthFilter(validator, List.of("ccd_data"));
    }

    @Bean
    OncePerRequestFilter currentUserFilter() {
      return new OncePerRequestFilter() {
        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                        FilterChain chain) throws IOException, ServletException {
          CURRENT_USER.set(request.getHeader(HttpHeaders.AUTHORIZATION));
          try {
            chain.doFilter(request, response);
          } finally {
            CURRENT_USER.remove();
          }
        }
      };
    }

    @Bean({"objectMapper", "ccd_mapper", "ccdCaseDataObjectMapper"})
    ObjectMapper objectMapper() {
      return new ObjectMapper().findAndRegisterModules();
    }

    @Bean
    ConflictAdvice conflictAdvice() {
      return new ConflictAdvice();
    }

    @RestControllerAdvice
    static class ConflictAdvice {
      @ExceptionHandler(IllegalStateException.class)
      ResponseEntity<String> conflict(IllegalStateException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ex.getMessage());
      }
    }

    @Bean
    CCDConfig<TestCase, TestState, TestRole> config(JdbcTemplate jdbc) {
      return new CCDConfig<>() {
        @Override
        public Set<String> caseTypeIds() {
          return Set.of(CASE_TYPE);
        }

        @Override
        public void configureDecentralised(DecentralisedConfigBuilder<TestCase, TestState, TestRole> builder) {
          builder.caseType(CASE_TYPE, CASE_TYPE, CASE_TYPE);
          builder.jurisdiction("TEST", "Test", "Test");
          builder.decentralisedEvent("readOnly", payload -> SubmitResponse.defaultResponse()).forAllStates();
          builder.decentralisedEvent("whoAmI",
              payload -> SubmitResponse.<TestState>builder().confirmationHeader(CURRENT_USER.get()).build(),
              payload -> new TestCase(payload.caseData().value() + " for " + CURRENT_USER.get()))
              .forAllStates();
          builder.decentralisedEvent("reject", payload -> SubmitResponse.<TestState>builder()
              .errors(List.of("invalid")).build()).forAllStates();
          builder.decentralisedEvent("openOnly", payload -> SubmitResponse.defaultResponse())
              .forState(TestState.Open);
          builder.decentralisedEvent("serial", payload -> SubmitResponse.defaultResponse(),
              payload -> payload.caseData()).forAllStates().nonConcurrent();
          builder.externalEvent(GREET, submit -> submit.payload().text().isBlank()
                  ? ExternalSubmitResponse.rejected("Say something")
                  : ExternalSubmitResponse.accepted(submit.payload().text(), "Greeted by " + submit.user().id()))
              .forAllStates()
              .onStart(start -> {
                // The start handler loads what it needs; here, the case's stored value.
                String value = jdbc.queryForObject("select data ->> 'value' from ccd.case_data where reference = ?",
                    String.class, start.caseReference());
                // A frontend says what the case cannot, such as whom to greet, in the client context.
                String name = start.clientContext().as(Addressee.class).map(Addressee::name).orElse(value);
                return "grumpy".equals(value)
                    ? ExternalStartResponse.rejected("Not today")
                    : ExternalStartResponse.started(new Greeting("hello " + name));
              });
          builder.externalEvent(WAVE, submit -> ExternalSubmitResponse.accepted("Waved", "Waved")).forAllStates();
          // Reports the state the case was in before the event, as an enum constant.
          builder.externalEvent(PRIOR_STATE, submit -> ExternalSubmitResponse.accepted(
                  "was " + submit.state(), String.valueOf(submit.state() == TestState.Open)))
              .forAllStates()
              .onStart(start -> ExternalStartResponse.started(new Greeting("started in " + start.state())));
          // A decentralised event's start reads what the frontend said, such as the task it was started from.
          builder.decentralisedEvent("address", payload -> SubmitResponse.defaultResponse(),
              payload -> new TestCase(payload.clientContext().as(Addressee.class).map(Addressee::name)
                  .orElse(payload.caseData().value()))).forAllStates();
          builder.decentralisedEvent("conflict", payload -> {
            throw new IllegalStateException("The case is already being changed");
          }).forAllStates();
          builder.decentralisedEvent("writeRow", payload -> {
            jdbc.update("insert into public.audited_rows (stored_value) values (?)", payload.caseData().value());
            return SubmitResponse.defaultResponse();
          }).forAllStates();
          builder.decentralisedEvent("metadata", payload -> SubmitResponse.<TestState>builder()
              .warnings(List.of("check"))
              .confirmationHeader("Done")
              .confirmationBody("Saved")
              .state(TestState.Closed)
              .caseSecurityClassification(Classification.PRIVATE)
              .build()).forAllStates();
          // Reports the state the case was in before the event, then closes it.
          builder.decentralisedEvent("priorState", payload -> SubmitResponse.<TestState>builder()
                  .confirmationHeader("was " + payload.state())
                  .state(TestState.Closed)
                  .build(),
              payload -> new TestCase("started in " + payload.state())).forAllStates();
          builder.decentralisedEvent("createPriorState", payload -> SubmitResponse.<TestState>builder()
              .confirmationHeader("was " + payload.state())
              .build()).initialState(TestState.Open);
          builder.event("legacy").forAllStates().aboutToSubmitCallback((details, before) ->
              AboutToStartOrSubmitResponse.<TestCase, TestState>builder()
                  .data(new TestCase("from callback"))
                  .build());
          builder.event("create").initialState(TestState.Open).aboutToSubmitCallback((details, before) ->
              AboutToStartOrSubmitResponse.<TestCase, TestState>builder()
                  .data(new TestCase("created"))
                  .build());
          builder.event("createReject").initialState(TestState.Open).aboutToSubmitCallback((details, before) ->
              AboutToStartOrSubmitResponse.<TestCase, TestState>builder()
                  .errors(List.of("cannot create"))
                  .build());
        }
      };
    }

    @Bean
    ResolvedConfigRegistry resolvedConfigRegistry(List<CCDConfig<?, ?, ?>> configs) {
      return new ResolvedConfigRegistry(new CCDDefinitionGenerator(configs, null).loadConfigs());
    }

    @Bean
    CaseView<TestCase, TestState> caseView() {
      return new CaseView<>() {
        @Override
        public Set<String> caseTypeIds() {
          return Set.of(CASE_TYPE);
        }

        @Override
        public TestCase getCase(CaseViewRequest<TestState> request, TestCase blobCase) {
          // A case view can show a case differently from how it is stored.
          return "stored".equals(blobCase.value()) ? new TestCase("as viewed") : blobCase;
        }
      };
    }
  }
}
