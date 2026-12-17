package uk.gov.hmcts.divorce.cftlib;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.Message;

import java.lang.reflect.UndeclaredThrowableException;
import java.net.InetSocketAddress;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.HashMap;
import feign.FeignException;
import java.util.stream.StreamSupport;

import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.apache.http.NameValuePair;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.client.methods.HttpRequestBase;
import org.apache.http.client.methods.HttpPut;
import org.apache.http.client.entity.UrlEncodedFormEntity;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.apache.http.message.BasicNameValuePair;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClientBuilder;
import org.apache.http.util.EntityUtils;
import org.mockito.ArgumentCaptor;

import static org.awaitility.Awaitility.await;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.jms.core.MessagePostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import uk.gov.hmcts.divorce.bundling.BundlePublisher;
import uk.gov.hmcts.divorce.bundling.CaseworkerCreateBundle;
import uk.gov.hmcts.divorce.bundling.CaseworkerCreateBundleMissingDocument;
import uk.gov.hmcts.ccd.sdk.testing.DocmosisStubController;
import uk.gov.hmcts.divorce.bundling.model.CaseBundle;
import uk.gov.hmcts.divorce.callback.CallbackLoggingFilter;
import uk.gov.hmcts.divorce.divorcecase.model.CaseData;
import uk.gov.hmcts.divorce.stubs.StubDocumentStore;
import uk.gov.hmcts.divorce.divorcecase.model.State;
import uk.gov.hmcts.divorce.divorcecase.NoFaultDivorce;
import uk.gov.hmcts.divorce.simplecase.SimpleCaseClaims;
import uk.gov.hmcts.divorce.simplecase.SimpleCaseConfiguration;
import uk.gov.hmcts.divorce.simplecase.UrlCallbackController;
import uk.gov.hmcts.divorce.simplecase.model.SimpleCaseData;
import uk.gov.hmcts.divorce.simplecase.model.SimpleCasePriority;
import uk.gov.hmcts.divorce.simplecase.model.SimpleCaseState;
import uk.gov.hmcts.divorce.sow014.nfd.CaseworkerMaintainCaseLink;
import uk.gov.hmcts.divorce.sow014.nfd.CaseworkerOverrideEventMetadata;
import uk.gov.hmcts.divorce.sow014.nfd.CaseworkerPopulateSearchCriteria;
import uk.gov.hmcts.divorce.sow014.nfd.CaseworkerSignificantItem;
import uk.gov.hmcts.divorce.sow014.nfd.DecentralisedCaseworkerAddNote;
import uk.gov.hmcts.divorce.sow014.nfd.ExternalGreetingEvent;
import uk.gov.hmcts.divorce.sow014.nfd.DecentralisedCaseworkerAddNoteFailure;
import uk.gov.hmcts.divorce.sow014.nfd.DecentralisedOverrideEventMetadata;
import uk.gov.hmcts.divorce.sow014.nfd.FailingSubmittedCallback;
import uk.gov.hmcts.ccd.sdk.jackson.UnwrappedPrefixModule;
import uk.gov.hmcts.divorce.roundtrip.RoundTripFixture;
import uk.gov.hmcts.divorce.sow014.nfd.CaseworkerRoundTripData;
import uk.gov.hmcts.divorce.sow014.nfd.ApiFirstTaskCancelEvent;
import uk.gov.hmcts.divorce.sow014.nfd.ApiFirstTaskCompleteEvent;
import uk.gov.hmcts.divorce.sow014.nfd.ApiFirstTaskDelayedEvent;
import uk.gov.hmcts.divorce.sow014.nfd.ApiFirstTaskEvent;
import uk.gov.hmcts.divorce.sow014.nfd.ApiFirstTaskReconfigureEvent;
import uk.gov.hmcts.divorce.sow014.nfd.PublishedEvent;
import uk.gov.hmcts.divorce.sow014.nfd.ReturnErrorWhenCreateAPIFirstTask;
import uk.gov.hmcts.divorce.sow014.nfd.ReturnErrorWhenCreateTestCase;
import uk.gov.hmcts.divorce.sow014.nfd.SubmittedConfirmationCallback;
import uk.gov.hmcts.divorce.jsonlegacy.BaseJsonLegacyController;
import uk.gov.hmcts.divorce.jsonlegacy.JsonLegacyCcdConfig;
import uk.gov.hmcts.divorce.jsonlegacy.JsonLegacyJavaOverrideEvent;
import uk.gov.hmcts.ccd.sdk.type.CaseLink;
import uk.gov.hmcts.ccd.sdk.type.ListValue;
import uk.gov.hmcts.ccd.sdk.CaseReindexingService;
import uk.gov.hmcts.ccd.sdk.ActorAttribution;
import uk.gov.hmcts.ccd.sdk.RetainAndDisposePolicy;
import uk.gov.hmcts.ccd.sdk.SystemEventExecutionResult;
import uk.gov.hmcts.ccd.sdk.CaseEventHistory;
import uk.gov.hmcts.ccd.sdk.CaseHistoryEvent;
import uk.gov.hmcts.ccd.sdk.SystemEventExecutor;
import uk.gov.hmcts.ccd.sdk.SystemEventResult;
import uk.gov.hmcts.ccd.sdk.retention.RetainAndDisposeProperties;
import uk.gov.hmcts.ccd.sdk.taskmanagement.model.TaskAction;
import uk.gov.hmcts.reform.ccd.client.CoreCaseDataApi;
import uk.gov.hmcts.reform.ccd.client.model.CaseDataContent;
import uk.gov.hmcts.reform.ccd.client.model.CaseDetails;
import uk.gov.hmcts.reform.ccd.client.model.Event;
import uk.gov.hmcts.reform.ccd.client.model.StartEventResponse;
import uk.gov.hmcts.reform.idam.client.IdamClient;
import uk.gov.hmcts.rse.ccd.lib.Database;
import uk.gov.hmcts.rse.ccd.lib.test.CftlibTest;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestPropertySource(properties = {
    "spring.jms.servicebus.enabled=true",
    "ccd.servicebus.destination=ccd-case-events-test",
    "ccd.servicebus.scheduler-enabled=true",
    "ccd.servicebus.schedule=*/1 * * * * *",
    "ccd.decentralised-runtime.retain-and-dispose.mode=live",
    "ccd.decentralised-runtime.retain-and-dispose.cron=-",
    "ccd.decentralised-runtime.retain-and-dispose.system-user.username=dummysystemupdate@test.com",
    "ccd.decentralised-runtime.retain-and-dispose.system-user.password=password",
    "ccd.decentralised-runtime.system-user.id=00000000-0000-0000-0000-000000000042",
    "ccd.decentralised-runtime.system-user.username=e2e-system-user",
    "ccd.decentralised-runtime.system-user.first-name=E2E",
    "ccd.decentralised-runtime.system-user.last-name=System",
    "spring.autoconfigure.exclude=com.azure.spring.cloud.autoconfigure.implementation.jms.ServiceBusJmsAutoConfiguration"
})
@Slf4j
public class TestWithCCD extends CftlibTest {

    @Autowired
    private IdamClient idam;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private CoreCaseDataApi ccdApi;

    @Autowired
    NamedParameterJdbcTemplate db;

    @Autowired
    private JpaCaseNoteRepository jpaCaseNoteRepository;

    @Autowired
    private SimpleCaseClaims claims;

    @Autowired
    private CaseReindexingService reindexQueueService;

    @Autowired
    private SystemEventExecutor systemEventExecutor;

    @Autowired
    private CaseEventHistory caseEventHistory;

    @Autowired
    private ExternalGreetingEvent greetingEvent;

    @Autowired
    @Qualifier("retainAndDisposeTask")
    private Runnable retainAndDisposeTask;

    @Autowired
    private CftlibRetainAndDisposePolicy retainAndDisposePolicy;

    @Autowired
    private RetainAndDisposeProperties retainAndDisposeProperties;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JmsTemplate jmsTemplate;

    @Autowired
    private StubDocumentStore stubDocumentStore;

    @Autowired
    private DocmosisStubController docmosisStub;

    private long firstEventId;
    private static final String BASE_URL = "http://localhost:4452";
    private static final String TASK_LIST_SUMMARY_FIELD = "simpleCaseClaimSummary";
    private static final String SERVICE_BASE_URL = "http://localhost:4013";
    private static final String CDAM_BASE_URL = "http://localhost:4455";
    private static final String EXTERNAL_CALLBACK_HOST = "127.0.0.1";
    private static final int EXTERNAL_CALLBACK_PORT = 4014;
    private static final String ELASTICSEARCH_BASE_URL = "http://localhost:9200";
    private static final Duration ELASTICSEARCH_ASSERTION_TIMEOUT = Duration.ofSeconds(75);
    private static final String TASK_MANAGEMENT_BASE_URL = "http://localhost:8087";
    private static final String ACCEPT_CREATE_CASE =
        "application/vnd.uk.gov.hmcts.ccd-data-store-api.create-case.v2+json;charset=UTF-8";
    private static final String ACCEPT_CREATE_EVENT =
        "application/vnd.uk.gov.hmcts.ccd-data-store-api.create-event.v2+json;charset=UTF-8";
    private static final String ACCEPT_CASE =
        "application/vnd.uk.gov.hmcts.ccd-data-store-api.case.v2+json;charset=UTF-8";
    private static final String ACCEPT_CASE_EVENTS =
        "application/vnd.uk.gov.hmcts.ccd-data-store-api.case-events.v2+json;charset=UTF-8";
    private static final String ACCEPT_UI_CASE_VIEW =
        "application/vnd.uk.gov.hmcts.ccd-data-store-api.ui-case-view.v2+json;charset=UTF-8";
    private static final String ACCEPT_UI_EVENT_VIEW =
        "application/vnd.uk.gov.hmcts.ccd-data-store-api.ui-event-view.v2+json;charset=UTF-8";
    private static final String ACCEPT_UI_START_EVENT =
        "application/vnd.uk.gov.hmcts.ccd-data-store-api.ui-start-event-trigger.v2+json;charset=UTF-8";
    private static final String ACCEPT_UI_START_CASE_TRIGGER =
        "application/vnd.uk.gov.hmcts.ccd-data-store-api.ui-start-case-trigger.v2+json;charset=UTF-8";
    private static final String ACCEPT_UI_BANNERS =
        "application/vnd.uk.gov.hmcts.ccd-data-store-api.ui-banners.v2+json;charset=UTF-8";
    private static final String ACCEPT_UI_JURISDICTION_CONFIGS =
        "application/vnd.uk.gov.hmcts.ccd-data-store-api.ui-jurisdiction-configs.v2+json;charset=UTF-8";
    private static final String ACCEPT_CASE_DATA_VALIDATE =
        "application/vnd.uk.gov.hmcts.ccd-data-store-api.case-data-validate.v2+json;charset=UTF-8";
    private static final String API_FIRST_TASK_EVENT_ID = ApiFirstTaskEvent.EVENT_ID;
    private static final String API_FIRST_TASK_COMPLETE_EVENT_ID = ApiFirstTaskCompleteEvent.EVENT_ID;
    private static final String API_FIRST_TASK_CANCEL_EVENT_ID = ApiFirstTaskCancelEvent.EVENT_ID;
    private static final String API_FIRST_TASK_RECONFIGURE_EVENT_ID = ApiFirstTaskReconfigureEvent.EVENT_ID;
    private static final String API_FIRST_TASK_DELAYED_EVENT_ID = ApiFirstTaskDelayedEvent.EVENT_ID;
    private static final String JSON_LEGACY_CREATE_EVENT_ID = "json-legacy-create";
    private static final String JSON_LEGACY_EVENT_ID = "json-legacy-dispatch";
    private static final String JSON_LEGACY_NO_CALLBACK_EVENT_ID = "json-legacy-no-callback";
    private static final String JSON_LEGACY_EXTERNAL_SUBMITTED_EVENT_ID = "json-legacy-external-submitted";
    private static final String JSON_LEGACY_SUBMITTED_STATE_LABEL = "JSON submitted label";
    private String apiFirstTaskId;
    private String waTaskId;
    private long jsonLegacyCaseTypeACaseRef;
    private long jsonLegacyCaseTypeBCaseRef;

    @TestConfiguration
    static class ServiceBusTestConfiguration {

        @Bean
        ConnectionFactory connectionFactory() {
            ConnectionFactory factory = mock(ConnectionFactory.class);
            jakarta.jms.Connection connection = mock(jakarta.jms.Connection.class);
            jakarta.jms.Session session = mock(jakarta.jms.Session.class);
            jakarta.jms.MessageProducer producer = mock(jakarta.jms.MessageProducer.class);
            jakarta.jms.Queue queue = mock(jakarta.jms.Queue.class);
            jakarta.jms.Topic topic = mock(jakarta.jms.Topic.class);

            try {
                when(factory.createConnection()).thenReturn(connection);
                when(connection.createSession(anyBoolean(), anyInt())).thenReturn(session);
                when(session.createQueue(anyString())).thenReturn(queue);
                when(session.createTopic(anyString())).thenReturn(topic);
                when(session.createProducer(any())).thenReturn(producer);
            } catch (jakarta.jms.JMSException ex) {
                throw new RuntimeException(ex);
            }
            return factory;
        }

        @Bean
        static BeanPostProcessor jmsTemplateSpyPostProcessor() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String beanName) {
                    if (bean instanceof JmsTemplate jmsTemplate) {
                        JmsTemplate spy = spy(jmsTemplate);
                        doNothing().when(spy).convertAndSend(anyString(), any(), any(MessagePostProcessor.class));
                        return spy;
                    }
                    return bean;
                }
            };
        }

        @Bean
        CftlibRetainAndDisposePolicy retainAndDisposePolicy() {
            return new CftlibRetainAndDisposePolicy();
        }
    }

    static class CftlibRetainAndDisposePolicy implements RetainAndDisposePolicy {
        private List<Long> candidates = List.of();

        void candidates(Long... caseReferences) {
            candidates = List.of(caseReferences);
        }

        @Override
        public Set<String> caseTypes() {
            return Set.of(SimpleCaseConfiguration.CASE_TYPE);
        }

        @Override
        public List<Long> findCandidatesForDisposal() {
            return candidates;
        }
    }

    @Order(50)
    @Test
    public void replayedSubmissionShouldReturnOriginalSnapshot() throws Exception {
        var noteText = "Snapshot note " + UUID.randomUUID();
        Map<String, Object> eventData = Map.of("note", noteText);

        var startEvent = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            String.valueOf(caseRef),
            "caseworker-add-note");

        var initialRequest = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            "caseworker-add-note",
            eventData,
            startEvent.getToken()
        );

        var initialResponse = HttpClientBuilder.create().build().execute(initialRequest);
        assertThat(initialResponse.getStatusLine().getStatusCode(), equalTo(201));

        String initialBody = EntityUtils.toString(initialResponse.getEntity());
        JsonNode initialPayload = mapper.readTree(initialBody);
        JsonNode initialCaseDataNode = initialPayload.get("data");
        assertThat("case data should be present on first submission", initialCaseDataNode, is(notNullValue()));
        Map<String, Object> initialCaseData =
            mapper.convertValue(initialCaseDataNode, new TypeReference<Map<String, Object>>() {});

        // mutate the case with a different event to simulate later activity
        addNote();

        var replayRequest = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            "caseworker-add-note",
            eventData,
            startEvent.getToken()
        );

        var replayResponse = HttpClientBuilder.create().build().execute(replayRequest);
        assertThat(replayResponse.getStatusLine().getStatusCode(), equalTo(201));

        String replayBody = EntityUtils.toString(replayResponse.getEntity());
        JsonNode replayPayload = mapper.readTree(replayBody);
        JsonNode replayCaseDataNode = replayPayload.get("data");
        assertThat("case data should be present on replay submission", replayCaseDataNode, is(notNullValue()));
        Map<String, Object> replayCaseData =
            mapper.convertValue(replayCaseDataNode, new TypeReference<Map<String, Object>>() {});

        @SuppressWarnings("unchecked")
        var initialNotes = (List<Map<String, Object>>) initialCaseData.get("notes");
        @SuppressWarnings("unchecked")
        var replayNotes = (List<Map<String, Object>>) replayCaseData.get("notes");

        assertThat("Initial submission should include notes", initialNotes, is(notNullValue()));
        assertThat("Replay response should include notes", replayNotes, is(notNullValue()));

        assertThat(
            String.format(
                "Snapshot should have same note count as original submission (expected %d, got %d)",
                initialNotes.size(),
                replayNotes.size()
            ),
            replayNotes.size(),
            equalTo(initialNotes.size())
        );

        assertThat("Entire case data payload should match the original event snapshot",
            replayCaseData, equalTo(initialCaseData));
    }

    @Order(1)
    @Test
    public void nonConcurrentCaseCreation() throws Exception {
        var start = ccdApi.startCase(getAuthorisation("TEST_SOLICITOR@mailinator.com"),
            getServiceAuth(),
            NoFaultDivorce.getCaseType(),
            "create-test-application");

        var startData = mapper.readValue(mapper.writeValueAsString(start.getCaseDetails().getData()), CaseData.class);
        assertThat(startData.getSetInAboutToStart(), equalTo("My custom value"));

        start.getCaseDetails();
        var token = start.getToken();

        var documentId = "12345678-1234-1234-1234-123456789012";
        var documentBaseUrl = "http://localhost/documents/" + documentId;
        var body = Map.of(
            "data", Map.ofEntries(
                Map.entry("applicationType", "soleApplication"),
                Map.entry("applicant1SolicitorRepresented", "No"),
                Map.entry("applicant2SolicitorRepresented", "No"),
                Map.entry("testDocument", Map.of(
                    "document_url", documentBaseUrl,
                    "document_binary_url", documentBaseUrl + "/binary",
                    "document_filename", "test.pdf"
                ))
                // applicant2@gmail.com  =  6e508b49-1fa8-3d3c-8b53-ec466637315b
            ),
            "event", Map.of(
                "id", "create-test-application",
                "summary", "",
                "description", ""
            ),
            "event_token", token,
            "ignore_warning", false,
            "supplementary_data_request", Map.of(
            "$set", Map.of(
                "orgs_assigned_users.organisationA", 22,
                    "baz", "qux"
                ),
            "$inc", Map.of(
                "orgs_assigned_users.organisationB", -4,
                    "foo", 5
                )
            )
        );

        var createCase = buildRequest(
            "TEST_SOLICITOR@mailinator.com",
            BASE_URL + "/data/case-types/" + NoFaultDivorce.getCaseType() + "/cases?ignore-warning=false",
            HttpPost::new);
        withCcdAccept(createCase, ACCEPT_CREATE_CASE);

        createCase.setEntity(new StringEntity(mapper.writeValueAsString(body), ContentType.APPLICATION_JSON));
        var response = HttpClientBuilder.create().build().execute(createCase);
        var responseBody = EntityUtils.toString(response.getEntity());
        Map<String, Object> r = mapper.readValue(responseBody, new TypeReference<>() {});
        caseRef = Long.parseLong((String) r.get("id"));
        assertThat(response.getStatusLine().getStatusCode(), equalTo(201));
        assertThat(r.get("state"), equalTo("Submitted"));

        // Check we can load the case
        var c = ccdApi.getCase(getAuthorisation("TEST_SOLICITOR@mailinator.com"), getServiceAuth(), String.valueOf(caseRef));
        assertThat(c.getState(), equalTo("Submitted"));
        assertThat(c.getLastModified(), greaterThan(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(5)));
        var caseData = mapper.readValue(mapper.writeValueAsString(c.getData()), CaseData.class);
        assertThat(caseData.getApplicant1().getFirstName(), equalTo("app1_first_name"));
        assertThat(caseData.getApplicant2().getFirstName(), equalTo("app2_first_name"));
        assertThat(caseData.getTestDocument(), is(notNullValue()));
        assertThat(caseData.getTestDocument().getFilename(), equalTo("test.pdf"));
    }

    @Order(21)
    @Test
    public void shouldUpdateDocumentMetadataViaCaseFileViewEndpoint() throws Exception {
        var currentCase = ccdApi.getCase(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            String.valueOf(caseRef)
        );

        Integer version = currentCase.getVersion();
        if (version == null) {
            version = db.queryForObject(
                "SELECT version FROM ccd.case_data WHERE reference = :ref",
                Map.of("ref", caseRef),
                Integer.class
            );
        }
        assertThat(version, is(notNullValue()));
        System.out.println("DEBUG case version before document update: " + version);
        ObjectNode body = mapper.createObjectNode();
        body.put("attribute_path", "testDocument");
        body.put("case_version", version);
        body.putNull("category_id");

        var request = buildRequest("TEST_CASE_WORKER_USER@mailinator.com",
            BASE_URL + "/documentData/caseref/" + caseRef,
            HttpPut::new);
        request.setEntity(new StringEntity(body.toString(), ContentType.APPLICATION_JSON));

        var response = HttpClientBuilder.create().build().execute(request);
        var responseBody = EntityUtils.toString(response.getEntity());
        int status = response.getStatusLine().getStatusCode();
        assertThat("document update response: " + responseBody,
            status, equalTo(200));
        assertThat("document update response: " + responseBody,
            responseBody, not(containsString("big test gap!!!!")));

        if (status == 200) {
            Map<String, Object> categoriesAndDocuments = mapper.readValue(responseBody, new TypeReference<>() {});
            assertThat(categoriesAndDocuments.get("case_version"), equalTo(version));
        }
    }

    private long caseRef;
    private long simpleCaseRef;

    @Order(199)
    @Test
    public void shouldPopulateAndResubmitSearchCriteriaWithoutDeletePermission() throws Exception {
        String user = "TEST_CASE_WORKER_USER@mailinator.com";
        String eventId = CaseworkerPopulateSearchCriteria.CASEWORKER_POPULATE_SEARCH_CRITERIA;
        String reference = String.valueOf(caseRef);
        String expectedValue = CaseData.formatCaseRef(caseRef);
        var start = ccdApi.startEvent(getAuthorisation(user), getServiceAuth(), reference, eventId);
        var populate = prepareEventRequestWithToken(user, eventId, Map.of(), start.getToken());

        try (var client = HttpClientBuilder.create().build()) {
            try (var response = client.execute(populate)) {
                String body = EntityUtils.toString(response.getEntity());
                assertThat(body, response.getStatusLine().getStatusCode(), equalTo(201));
                var references = mapper.readTree(body).at("/data/SearchCriteria/OtherCaseReferences");
                assertThat(references.size(), equalTo(1));
                assertThat(references.at("/0/value").asText(), equalTo(expectedValue));
            }

            // The caseworker can read SearchCriteria but cannot delete collection items.
            var next = ccdApi.startEvent(getAuthorisation(user), getServiceAuth(), reference, eventId);
            var criteria = next.getCaseDetails().getData().get("SearchCriteria");
            JsonNode projected = mapper.valueToTree(criteria);
            assertThat(projected.at("/OtherCaseReferences/0/value").asText(), equalTo(expectedValue));
            assertThat(projected.at("/OtherCaseReferences/0/id").asText(""), not(equalTo("")));

            var resubmit = prepareEventRequestWithToken(
                user, eventId, Map.of("SearchCriteria", criteria), next.getToken());
            try (var response = client.execute(resubmit)) {
                String body = EntityUtils.toString(response.getEntity());
                assertThat(body, response.getStatusLine().getStatusCode(), equalTo(201));
            }
        }
    }

    @Order(2)
    @Test
    public void addNotes() throws Exception {

        addNote();
        addNote();

        var get = buildRequest(
            "TEST_CASE_WORKER_USER@mailinator.com",
            BASE_URL + "/cases/" + caseRef,
            HttpGet::new);
        withCcdAccept(get, ACCEPT_CASE);

        var response = HttpClientBuilder.create().build().execute(get);
        var result = mapper.readValue(EntityUtils.toString(response.getEntity()), Map.class);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(200));
        var data = (Map) result.get("data");
        var caseData = mapper.readValue(mapper.writeValueAsString(data), CaseData.class);
        assertThat(caseData.getNotes().size(), equalTo(2));
        // Notes are ordered by creation desc
        assertThat(caseData.getNotes().get(0).getValue().getNote(), equalTo("Test note 1"));
    }

    @Order(3)
    @Test
    public void getEventHistory() throws Exception {
        var get = buildRequest(
            "TEST_CASE_WORKER_USER@mailinator.com",
            BASE_URL + "/cases/" + caseRef + "/events",
            HttpGet::new);
        withCcdAccept(get, ACCEPT_CASE_EVENTS);

        var response = HttpClientBuilder.create().build().execute(get);
        System.out.println(response.getEntity().getContent());
        Map<String, Object> result
                = mapper.readValue(EntityUtils.toString(response.getEntity()), new TypeReference<>() {});
        assertThat(response.getStatusLine().getStatusCode(), equalTo(200));
        var auditEvents = (List) result.get("auditEvents");
        assertThat(auditEvents.size(), equalTo(3));
        for (Object event : auditEvents) {
            assertThat(((Map) event).get("data"), equalTo(Map.of()));
            assertThat(((Map) event).get("data_classification"), equalTo(Map.of()));
        }
        var firstEvent = (Map) auditEvents.getLast();
        // First event should be in the 'Holding' state
        assertThat(firstEvent.get("state_id"), equalTo("Submitted"));
        assertThat(firstEvent.get("state_name"), equalTo("Submitted"));

        // Dates should be in UTC time so check it is within 2 mins of now
        String createdDateString = (String) firstEvent.get("created_date");

        LocalDateTime createdLocalDateTime = LocalDateTime.parse(createdDateString);

        Instant actualCreatedInstant = createdLocalDateTime.atZone(ZoneOffset.UTC).toInstant();

        Instant nowUtc = Instant.now();
        Duration maxAllowedDeviation = Duration.ofMinutes(2);
        Duration timeDifference = Duration.between(actualCreatedInstant, nowUtc).abs();
        assertThat(timeDifference, is(lessThanOrEqualTo(maxAllowedDeviation)));

        // Services can look up the same history without calling CCD
        List<CaseHistoryEvent> history = caseEventHistory.eventMetadata(caseRef);
        assertThat(history, hasSize(auditEvents.size()));
        for (int i = 0; i < history.size(); i++) {
            var shown = (Map) auditEvents.get(i);
            var event = history.get(i);
            // CCD's case events API gives the event's definition id as "id"
            assertThat(event.eventId(), equalTo(shown.get("id")));
            assertThat(event.eventName(), equalTo(shown.get("event_name")));
            assertThat(event.stateId(), equalTo(shown.get("state_id")));
            assertThat(event.summary(), equalTo(shown.get("summary")));
            assertThat(event.description(), equalTo(shown.get("description")));
            assertThat(event.userFirstName(), equalTo(shown.get("user_first_name")));
            assertThat(event.userLastName(), equalTo(shown.get("user_last_name")));
            // CCD may give the time at a lower precision
            Instant shownAt = LocalDateTime.parse((String) shown.get("created_date")).toInstant(ZoneOffset.UTC);
            assertThat(Duration.between(shownAt, event.createdAt()).abs(), lessThan(Duration.ofSeconds(1)));
        }

        // Each event's own id is unique and, newest first, descends
        var ids = history.stream().map(CaseHistoryEvent::id).toList();
        assertThat(ids, equalTo(ids.stream().distinct().sorted(Comparator.reverseOrder()).toList()));

        // Filtering drops the creation event and keeps the notes, newest first
        var notes = caseEventHistory.eventMetadata(caseRef, List.of("caseworker-add-note"));
        assertThat(notes, hasSize(2));
        assertThat(notes, equalTo(history.stream().filter(e -> e.eventId().equals("caseworker-add-note")).toList()));
        assertThat(history.stream().map(CaseHistoryEvent::eventId).toList(), hasItem("create-test-application"));

        var noteAndCreation = Set.of("caseworker-add-note", "create-test-application");
        assertThat(caseEventHistory.eventMetadata(caseRef, noteAndCreation),
            equalTo(history.stream().filter(e -> noteAndCreation.contains(e.eventId())).toList()));
        assertThat(caseEventHistory.eventMetadata(caseRef, List.of("no-such-event")), empty());
        assertThat(caseEventHistory.eventMetadata(caseRef, List.of()), empty());
    }

    @Order(4)
    @Test
    public void testAddNoteRunsConcurrently() throws Exception {
        var firstEvent = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(), String.valueOf(caseRef), "caseworker-add-note").getToken();

        var data = Map.of("note", "Test note 3");

        // Concurrent change to case notes should be allowed without raising a conflict
        addNote();

        var e = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            "caseworker-add-note",
            data,
            firstEvent);
        var response = HttpClientBuilder.create().build().execute(e);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(201));
    }

    @Order(35)
    @Test
    public void createBundleRendersUploadsToCdamAndAttachesToCase() throws Exception {
        String user = "TEST_CASE_WORKER_USER@mailinator.com";
        int conversionsBefore = docmosisStub.convertedSources().size();

        var request = prepareEventRequest(user, CaseworkerCreateBundle.CASEWORKER_CREATE_BUNDLE, Map.of());
        var response = HttpClientBuilder.create().build().execute(request);
        var responseBody = EntityUtils.toString(response.getEntity());
        assertThat("bundle event should succeed: " + responseBody,
            response.getStatusLine().getStatusCode(), equalTo(201));
        Map<String, Object> payload = mapper.readValue(responseBody, new TypeReference<>() {});
        @SuppressWarnings("unchecked")
        Map<String, Object> afterSubmit = (Map<String, Object>) payload.get("after_submit_callback_response");
        assertThat(afterSubmit.get("confirmation_header"), equalTo("Hearing bundle requested"));

        // The event recorded the bundle as requested; the worker renders it in the background and the
        // service's handler completes it with the stored PDF.
        await().atMost(Duration.ofSeconds(60)).until(() -> "DONE".equals(caseBundles(user).get(0).getStitchStatus()));
        List<CaseBundle> bundles = caseBundles(user);
        assertThat(bundles, hasSize(1));
        CaseBundle bundle = bundles.get(0);
        assertThat(bundle.getTitle(), equalTo(CaseworkerCreateBundle.BUNDLE_TITLE));
        assertThat(bundle.getFileName(), equalTo("case-" + caseRef + "-hearing-bundle.pdf"));
        assertThat(bundle.getDocuments(), hasSize(5));
        assertThat(bundle.getDocuments().get(0).getValue().getName(),
            equalTo(CaseworkerCreateBundle.POTENTIAL_ENERGY_TITLE));
        String documentUrl = bundle.getStitchedDocument().getUrl();
        assertThat(bundle.getStitchedDocument().getBinaryUrl(), equalTo(documentUrl + "/binary"));

        // The toolkit uploaded through the real embedded CDAM and attached the document to the
        // case (case_id PATCHed onto the dm-store record), so it is not TTL-disposed.
        String documentId = documentUrl.substring(documentUrl.length() - 36);
        var storedDocument = stubDocumentStore.find(documentId).orElseThrow(
            () -> new AssertionError("stitched document " + documentId + " missing from dm-store stub"));
        assertThat(storedDocument.metadata().get("case_id"), equalTo(String.valueOf(caseRef)));
        assertThat(fetchCdamDocument(documentId).path("metadata").path("case_id").asText(),
            equalTo(String.valueOf(caseRef)));

        // Download the stitched binary through CDAM and assert on it semantically.
        var download = new HttpGet(CDAM_BASE_URL + "/cases/documents/" + documentId + "/binary");
        download.addHeader("Authorization", getAuthorisation(user));
        download.addHeader("ServiceAuthorization", cftlib().generateDummyS2SToken("nfdiv_case_api"));
        byte[] pdfBytes;
        try (var downloadResponse = HttpClientBuilder.create().build().execute(download)) {
            assertThat(downloadResponse.getStatusLine().getStatusCode(), equalTo(200));
            pdfBytes = EntityUtils.toByteArray(downloadResponse.getEntity());
        }
        try (PDDocument stitched = Loader.loadPDF(pdfBytes)) {
            assertThat(stitched.getNumberOfPages(), equalTo(bundle.getPageCount()));
            assertThat(stitched.getNumberOfPages(), greaterThanOrEqualTo(15));
            String text = new PDFTextStripper().getText(stitched);
            for (String expected : List.of(
                    CaseworkerCreateBundle.BUNDLE_TITLE, CaseworkerCreateBundle.APPLICATIONS_SECTION,
                    CaseworkerCreateBundle.EVIDENCE_SECTION, CaseworkerCreateBundle.CORRESPONDENCE_SECTION,
                    CaseworkerCreateBundle.POTENTIAL_ENERGY_TITLE, CaseworkerCreateBundle.MEDICAL_REPORT_TITLE,
                    CaseworkerCreateBundle.FLYING_PIG_TITLE,
                    // The office document went through the app's Docmosis stub.
                    "Stubbed Docmosis conversion of wordDocument2.docx",
                    // The recording is a page the service wrote in HTML.
                    CaseworkerCreateBundle.HEARING_RECORDING_TITLE, "Audio recording, 42 minutes.",
                    CaseworkerCreateBundle.HEARING_RECORDING_NOTE, CaseworkerCreateBundle.HEARING_RECORDING_URL,
                    // The expected-but-empty section renders the standard visible placeholder.
                    "There are no documents in this section.")) {
                assertThat(text, containsString(expected));
            }
            List<String> bookmarks = collectBookmarkTitles(stitched.getDocumentCatalog().getDocumentOutline());
            assertThat(bookmarks, hasItems(
                CaseworkerCreateBundle.APPLICATIONS_SECTION,
                CaseworkerCreateBundle.EVIDENCE_SECTION,
                CaseworkerCreateBundle.CORRESPONDENCE_SECTION,
                CaseworkerCreateBundle.POTENTIAL_ENERGY_TITLE,
                CaseworkerCreateBundle.HEARING_RECORDING_TITLE));
        }

        List<String> conversions = docmosisStub.convertedSources();
        assertThat(conversions.size(), equalTo(conversionsBefore + 1));
        assertThat(conversions.get(conversionsBefore), equalTo("wordDocument2.docx"));
        try (var httpTraffic = Files.lines(CallbackLoggingFilter.LOG_FILE.toAbsolutePath())) {
            assertThat("CDAM upload should be captured in http-traffic.log",
                httpTraffic.anyMatch(line -> line.contains("\"uri\":\"/documents\"")
                    && line.contains("\"method\":\"POST\"") && line.contains(documentId)),
                equalTo(true));
        }
    }

    @Order(36)
    @Test
    public void caseNotesDocumentFollowsEachNoteAddedThroughCcd() throws Exception {
        String note = "Notes document check " + UUID.randomUUID();
        var request = prepareEventRequest("TEST_CASE_WORKER_USER@mailinator.com", "caseworker-add-note",
            Map.of("note", note));
        var response = HttpClientBuilder.create().build().execute(request);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(201));
        long revision = db.queryForObject("SELECT case_revision FROM ccd.case_data WHERE reference = :ref",
            Map.of("ref", caseRef), Long.class);

        // The event submitted the changed notes at its revision; the worker renders and stores them and hands them
        // over with that revision.
        String sqlAtRevision = "SELECT url FROM case_notes_documents WHERE reference = :ref AND case_revision = :revision";
        Map<String, Object> atRevision = Map.of("ref", caseRef, "revision", revision);
        await().atMost(Duration.ofSeconds(60)).until(() -> !db.queryForList(sqlAtRevision, atRevision).isEmpty());
        String url = db.queryForObject(sqlAtRevision, atRevision, String.class);
        // CDAM stored it against the case. Users read it only once case data refers to it, which this
        // example leaves out, so check what reached the document store.
        var stored = stubDocumentStore.find(url.substring(url.length() - 36)).orElseThrow();
        assertThat(stored.metadata().get("case_id"), equalTo(String.valueOf(caseRef)));
        try (PDDocument pdf = Loader.loadPDF(stored.content())) {
            String text = new PDFTextStripper().getText(pdf);
            assertThat(text, containsString("Case notes"));
            assertThat(text, containsString(note));
        }

        // An event that leaves the notes as they are queues nothing.
        int versions = db.queryForObject("SELECT count(*) FROM case_notes_documents WHERE reference = :ref",
            Map.of("ref", caseRef), Integer.class);
        var unchanged = prepareEventRequest("TEST_CASE_WORKER_USER@mailinator.com",
            CaseworkerCreateBundle.CASEWORKER_CREATE_BUNDLE, Map.of());
        assertThat(HttpClientBuilder.create().build().execute(unchanged).getStatusLine().getStatusCode(),
            equalTo(201));
        // Hold the count for the whole window, so a document queued late fails rather than slipping past.
        await().during(Duration.ofSeconds(3)).atMost(Duration.ofSeconds(5)).until(() ->
            db.queryForObject("SELECT count(*) FROM case_notes_documents WHERE reference = :ref",
                Map.of("ref", caseRef), Integer.class), equalTo(versions));
    }

    @Order(39)
    @Test
    public void createBundleWithMissingDocumentSurfacesErrorAndPublishesNothing() throws Exception {
        String user = "TEST_CASE_WORKER_USER@mailinator.com";
        String sqlCountByCase = "SELECT count(*) FROM case_bundles WHERE reference = :ref";
        Integer before = db.queryForObject(sqlCountByCase, Map.of("ref", caseRef), Integer.class);
        String bundleFile = "case-" + caseRef + "-hearing-bundle.pdf";
        // Only hearing bundles: notes documents render in the background while this runs.
        long documentsBefore = stubDocumentStore.countNamed(bundleFile);

        var request = prepareEventRequest(
            user, CaseworkerCreateBundleMissingDocument.CASEWORKER_CREATE_BUNDLE_MISSING_DOC, Map.of());
        var response = HttpClientBuilder.create().build().execute(request);
        var responseBody = EntityUtils.toString(response.getEntity());
        // The event succeeds: it only records the bundle and submits it.
        assertThat("bundle event should succeed: " + responseBody,
            response.getStatusLine().getStatusCode(), equalTo(201));
        assertThat(before, greaterThan(0));
        List<CaseBundle> bundles = caseBundles(user);
        assertThat(bundles, hasSize(before + 1));
        CaseBundle requested = bundles.get(bundles.size() - 1);

        // The render then fails on the document CDAM cannot return: the service's handler is told, and
        // marks the bundle failed; nothing is left queued.
        await().atMost(Duration.ofSeconds(60)).until(() -> {
            List<CaseBundle> now = caseBundles(user);
            return "FAILED".equals(now.get(now.size() - 1).getStitchStatus());
        });
        assertThat(db.queryForObject("SELECT count(*) FROM bundling.doc_job WHERE case_reference = :ref AND job_key = :key",
            Map.of("ref", caseRef, "key", BundlePublisher.KEY_PREFIX + requested.getId()), Integer.class), equalTo(0));

        // Nothing was stored, and the earlier bundle is untouched.
        assertThat(stubDocumentStore.countNamed(bundleFile), equalTo(documentsBefore));
        assertThat(caseBundles(user).get(0).getStitchStatus(), equalTo("DONE"));
    }

    private List<CaseBundle> caseBundles(String user) throws Exception {
        var c = ccdApi.getCase(getAuthorisation(user), getServiceAuth(), String.valueOf(caseRef));
        var caseData = mapper.readValue(mapper.writeValueAsString(c.getData()), CaseData.class);
        return caseData.getCaseBundles() == null ? List.of()
            : caseData.getCaseBundles().stream().map(ListValue::getValue).toList();
    }

    private static List<String> collectBookmarkTitles(PDOutlineNode node) {
        List<String> titles = new ArrayList<>();
        PDOutlineItem child = node.getFirstChild();
        while (child != null) {
            titles.add(child.getTitle());
            titles.addAll(collectBookmarkTitles(child));
            child = child.getNextSibling();
        }
        return titles;
    }

    @Order(36)
    @Test
    void nonConcurrentEventRejectsStaleStartToken() throws Exception {
        String staleToken = startNonConcurrentEvent();
        String note = "non-concurrent stale " + UUID.randomUUID();

        addNote();

        assertThat(submitNonConcurrentEvent(note, staleToken), equalTo(409));
        assertThat(noteRows(note), equalTo(0));
    }

    @Order(37)
    @Test
    void nonConcurrentEventIdempotentReplayBypassesLaterConflict() throws Exception {
        String token = startNonConcurrentEvent();
        String note = "non-concurrent replay " + UUID.randomUUID();
        assertThat(submitNonConcurrentEvent(note, token), equalTo(201));

        addNote();

        assertThat(submitNonConcurrentEvent(note, token), equalTo(201));
        assertThat(noteRows(note), equalTo(1));
    }

    @Order(38)
    @Test
    void legacyBlobMutatingEventDoesNotBlockConcurrentDecentralisedEvent() throws Exception {
        String staleToken = startConcurrentAddNoteEvent();
        String note = "stale after legacy blob update " + UUID.randomUUID();
        String dueDate = "2040-01-01";
        Long revisionBefore = caseDataRevision();
        Integer blobVersionBefore = caseDataVersion();

        updateDueDate(dueDate);

        Integer blobVersionAfterLegacyUpdate = caseDataVersion();
        Long revisionAfterLegacyUpdate = caseDataRevision();
        assertThat(blobVersionAfterLegacyUpdate, equalTo(blobVersionBefore + 1));
        assertThat(revisionAfterLegacyUpdate, equalTo(revisionBefore + 1));
        assertThat(readCaseDataFromDb().get("dueDate"), equalTo(dueDate));
        assertThat(submitConcurrentEvent(note, staleToken), equalTo(201));
        assertThat(caseDataVersion(), equalTo(blobVersionAfterLegacyUpdate));
        assertThat(caseDataRevision(), equalTo(revisionAfterLegacyUpdate + 1));
        assertThat(readCaseDataFromDb().get("dueDate"), equalTo(dueDate));
        assertThat(noteRows(note), equalTo(1));
    }

    @Order(5)
    @Test
    public void testOptimisticLockOnJsonBlob() throws Exception {
        var firstEvent = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(), String.valueOf(caseRef), "caseworker-update-due-date").getToken();

        var data = Map.of("dueDate", "2020-01-01");

        // Concurrent change to json blob should be rejected
        updateDueDate();

        var e = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            "caseworker-update-due-date",
            data,
            firstEvent);
        var response = HttpClientBuilder.create().build().execute(e);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(409));
    }

    @Order(6)
    @SneakyThrows
    @Test
    void searchCases() {
        // Give some time to index the case created by the previous test
        await()
            .atMost(ELASTICSEARCH_ASSERTION_TIMEOUT)
            .ignoreExceptions()
            .until(this::caseAppearsInSearch);
    }

    @Test
    @Order(7)
    void shouldCreateSupplementaryDataWhenNotExists() throws Exception {
        final String url = BASE_URL + "/cases/" + caseRef + "/supplementary-data";
        var body = """
            {
              "supplementary_data_updates": {
                "$set": {
                  "orgs_assigned_users.organisationA": 22,
                  "baz": "qux"
                },
                "$inc": {
                  "orgs_assigned_users.organisationB": -4,
                  "foo": 5
                }
              }
            }""";

        var request = buildRequest("TEST_CASE_WORKER_USER@mailinator.com",
            url,
            HttpPost::new);

        request.setEntity(new StringEntity(body, ContentType.APPLICATION_JSON));

        var response = HttpClientBuilder.create().build().execute(request);

        assertThat(response.getStatusLine().getStatusCode(), equalTo(200));

        var result = mapper.readValue(EntityUtils.toString(response.getEntity()), Map.class);
        var data = (Map) result.get("supplementary_data");
        assertThat(data.get("orgs_assigned_users.organisationA"), equalTo(22));
        assertThat(data.get("foo"), equalTo(10));
        assertThat(data.get("orgs_assigned_users.organisationB"), equalTo(-8));
        assertThat(data.get("baz"), equalTo("qux"));
    }

    @Test
    @Order(8)
    void shouldUpdateSupplementaryData() throws Exception {
        final String url = BASE_URL + "/cases/" + caseRef + "/supplementary-data";
        var body = """
            {
              "supplementary_data_updates": {
                "$set": {
                  "orgs_assigned_users.organisationA": 21,
                  "foo": 8
                },
                "$inc": {
                  "orgs_assigned_users.organisationB": -4
                }
              }
            }""";

        var request = buildRequest("TEST_CASE_WORKER_USER@mailinator.com",
            url,
            HttpPost::new);

        request.setEntity(new StringEntity(body, ContentType.APPLICATION_JSON));

        var response = HttpClientBuilder.create().build().execute(request);

        assertThat(response.getStatusLine().getStatusCode(), equalTo(200));

        var result = mapper.readValue(EntityUtils.toString(response.getEntity()), Map.class);
        var data = (Map) result.get("supplementary_data");
        assertThat(data.get("orgs_assigned_users.organisationA"), equalTo(21));
        assertThat(data.get("foo"), equalTo(8));
        assertThat(data.get("orgs_assigned_users.organisationB"), equalTo(-12));
    }

    @Test
    @Order(9)
    @SneakyThrows
    void fetchesSupplementaryData() {
        final String url = BASE_URL + "/internal/cases/" + caseRef + "/event-triggers/caseworker-add-note";

        var request = buildRequest("TEST_CASE_WORKER_USER@mailinator.com",
            url,
            HttpGet::new);

        withCcdAccept(request, ACCEPT_UI_START_EVENT);

        var response = HttpClientBuilder.create().build().execute(request);

        assertThat(response.getStatusLine().getStatusCode(), equalTo(200));

        var result = mapper.readValue(EntityUtils.toString(response.getEntity()), Map.class);
        var supplementaryData = (Map) result.get("supplementary_data");

        assertNotNull(supplementaryData, "Supplementary data should not be null");

        var orgsAssignedUsers = (Map) supplementaryData.get("orgs_assigned_users");
        assertThat(orgsAssignedUsers.get("organisationA"), equalTo(21));
        // Should have been incremented by -4 three times.
        assertThat(orgsAssignedUsers.get("organisationB"), equalTo(-12));
        assertThat(supplementaryData.get("foo"), equalTo(8));
        assertThat(supplementaryData.get("baz"), equalTo("qux"));
    }

    @Test
    @Order(198)
    void persistenceUpsertShouldInjectHmctsServiceIdIntoElasticsearch() throws Exception {
        long directCaseRef = 1888000000000001L;
        long internalCaseId = 2888000000000001L;
        String expectedHmctsServiceId = "ABA1";

        Map<String, Object> caseDetails = new LinkedHashMap<>();
        caseDetails.put("id", directCaseRef);
        caseDetails.put("jurisdiction", NoFaultDivorce.JURISDICTION);
        caseDetails.put("case_type_id", NoFaultDivorce.getCaseType());
        caseDetails.put("state", "Submitted");
        caseDetails.put("case_data", Map.of());
        caseDetails.put("security_classification", "PUBLIC");
        caseDetails.put("version", 1);
        // Simulates CCD adding another top-level CaseDetails field.
        caseDetails.put("future_callback_message", "hello here is a random new field!");

        Map<String, Object> payload = Map.of(
            "internal_case_id", internalCaseId,
            "case_details", caseDetails,
            "event_details", Map.of(
                "case_type", NoFaultDivorce.getCaseType(),
                "event_id", CaseworkerRoundTripData.CASEWORKER_ROUNDTRIP_DATA,
                "event_name", "Populate round-trip data",
                "summary", "HMCTS service id injection",
                "description", "Persist via repository and verify supplementary data"
            )
        );

        var request = new HttpPost(SERVICE_BASE_URL + "/ccd-persistence/cases");
        request.addHeader("Content-Type", "application/json");
        request.addHeader("Authorization", getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"));
        request.addHeader("Idempotency-Key", UUID.randomUUID().toString());
        request.setEntity(new StringEntity(mapper.writeValueAsString(payload), ContentType.APPLICATION_JSON));

        try (var httpClient = HttpClientBuilder.create().build();
             var response = httpClient.execute(request)) {
            assertThat(response.getStatusLine().getStatusCode(), equalTo(200));
            EntityUtils.consumeQuietly(response.getEntity());
        }

        Map<String, Object> row = db.queryForMap(
            """
                SELECT id,
                       supplementary_data->>'HMCTSServiceId' AS hmcts_service_id
                  FROM ccd.case_data
                 WHERE reference = :reference
                """,
            Map.of("reference", directCaseRef)
        );
        assertThat("Persisted supplementary data should include HMCTSServiceId",
            row.get("hmcts_service_id"), equalTo(expectedHmctsServiceId));

        long caseDataId = ((Number) row.get("id")).longValue();
        try (var esClient = HttpClientBuilder.create().build()) {
            await()
                .pollInterval(Duration.ofSeconds(1))
                .atMost(ELASTICSEARCH_ASSERTION_TIMEOUT)
                .untilAsserted(() -> {
                    var esRequest = new HttpGet(ELASTICSEARCH_BASE_URL + "/e2e_cases/_doc/" + caseDataId);
                    try (var esResponse = esClient.execute(esRequest)) {
                        assertThat(esResponse.getStatusLine().getStatusCode(), equalTo(200));

                        var esPayload = mapper.readTree(EntityUtils.toString(esResponse.getEntity()));
                        var hmctsServiceId = esPayload.path("_source")
                            .path("supplementary_data")
                            .path("HMCTSServiceId")
                            .asText();
                        assertThat("Elasticsearch supplementary data should include HMCTSServiceId",
                            hmctsServiceId, equalTo(expectedHmctsServiceId));
                    }
                });
        }
    }

    @Test
    @Order(199)
    void shouldPropagateSupplementaryDataChangesToElasticSearch() throws Exception {
        final int expectedFooValue = 123;

        Long caseDataId = db.queryForObject(
            "SELECT id FROM ccd.case_data WHERE reference = :ref",
            Map.of("ref", caseRef),
            Long.class);
        assertThat("Case data id should not be null", caseDataId, is(notNullValue()));

        var updateBody = """
            {
              "supplementary_data_updates": {
                "$set": {
                  "foo": 123
                }
              }
            }""";

        var updateRequest = buildRequest(
            "TEST_CASE_WORKER_USER@mailinator.com",
            BASE_URL + "/cases/" + caseRef + "/supplementary-data",
            HttpPost::new);
        updateRequest.setEntity(new StringEntity(updateBody, ContentType.APPLICATION_JSON));

        var updateResponse = HttpClientBuilder.create().build().execute(updateRequest);
        assertThat(updateResponse.getStatusLine().getStatusCode(), equalTo(200));

        var payload = mapper.readTree(EntityUtils.toString(updateResponse.getEntity()));
        var supplementaryData = payload.path("supplementary_data");
        assertThat("Supplementary data response should contain foo", supplementaryData.path("foo").asInt(-1),
            equalTo(expectedFooValue));

        Map<String, Object> row = db.queryForMap(
            """
                SELECT (supplementary_data->>'foo')::integer AS foo,
                       trim(both '"' from to_json(coalesce(last_modified, created_date))::text) AS last_modified
                 FROM ccd.case_data
                 WHERE reference = :ref
                """,
            Map.of("ref", caseRef)
        );
        assertThat("Supplementary data in datastore should reflect update",
            row.get("foo"), equalTo(expectedFooValue));
        String expectedLastModified = (String) row.get("last_modified");

        await()
            .pollInterval(Duration.ofSeconds(1))
            .atMost(ELASTICSEARCH_ASSERTION_TIMEOUT)
            .untilAsserted(() -> {
                var esRequest = new HttpGet(ELASTICSEARCH_BASE_URL + "/e2e_cases/_doc/" + caseDataId);
                var esResponse = HttpClientBuilder.create().build().execute(esRequest);
                assertThat(esResponse.getStatusLine().getStatusCode(), equalTo(200));

                var esPayload = mapper.readTree(EntityUtils.toString(esResponse.getEntity()));
                var source = esPayload.path("_source");
                assertThat("Elasticsearch document should contain _source", source.isMissingNode(), is(false));

                assertThat("Elasticsearch _source should expose Logstash-compatible id field",
                    source.has("id"), is(true));
                assertThat("Elasticsearch _source should not expose internal case_data_id field",
                    source.has("case_data_id"), is(false));
                assertThat("Elasticsearch last_modified should match case_data.last_modified",
                    source.path("last_modified").asText(), equalTo(expectedLastModified));

                var fooValue = source.path("supplementary_data").path("foo").asInt(-1);
                assertThat("Supplementary data in Elasticsearch should reflect latest value",
                    fooValue, equalTo(expectedFooValue));
            });
    }

    @Test
    @Order(10)
    public void storedCaseDataFiltersExternalFields() throws Exception {
        String sql = "select data::text from ccd.case_data where reference = :ref";
        String storedJson = db.queryForObject(sql, Map.of("ref", caseRef), String.class);

        assertThat("Stored case data should not be null", storedJson, is(notNullValue()));

        var dataNode = mapper.readTree(storedJson);
        assertThat("External field 'note' must be filtered out", dataNode.has("note"), is(false));
        assertThat("External field 'notes' must be filtered out", dataNode.has("notes"), is(false));
        assertThat("Non-external field 'applicationType' should remain",
            dataNode.path("applicationType").asText(), equalTo("soleApplication"));
    }

    @Test
    @Order(11)
    @SneakyThrows
    void testUpdateFailsForUnsupportedOperator() {
        log.info("Testing failure for an unsupported operator on case {}", caseRef);
        final String url = BASE_URL + "/cases/" + caseRef + "/supplementary-data";
        // "$push" is not a supported operator according to the LLD.
        var body = """
            {
              "supplementary_data_updates": {
                "$push": {
                  "someArray": "value"
                }
              }
            }""";

        var request = buildRequest("TEST_CASE_WORKER_USER@mailinator.com", url, HttpPost::new);
        request.setEntity(new StringEntity(body, ContentType.APPLICATION_JSON));
        var response = HttpClientBuilder.create().build().execute(request);

        assertThat("Response code should be 400 Bad Request for unsupported operator",
            response.getStatusLine().getStatusCode(), equalTo(400));
    }

    @SneakyThrows
    @Order(12)
    @Test
    public void submittedCallbackResponseIsPropagated() {
        var token = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            String.valueOf(caseRef),
            SubmittedConfirmationCallback.EVENT_ID).getToken();

        var body = Map.of(
            "data", Collections.<String, Object>emptyMap(),
            "event", Map.of(
                "id", SubmittedConfirmationCallback.EVENT_ID,
                "summary", "confirmation header test",
                "description", "confirmation header test"
            ),
            "event_token", token,
            "ignore_warning", false
        );

        var request = buildRequest(
            "TEST_CASE_WORKER_USER@mailinator.com",
            BASE_URL + "/cases/" + caseRef + "/events",
            HttpPost::new);
        withCcdAccept(request, ACCEPT_CREATE_EVENT);

        request.setEntity(new StringEntity(mapper.writeValueAsString(body), ContentType.APPLICATION_JSON));
        var response = HttpClientBuilder.create().build().execute(request);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(201));

        var responseBody = EntityUtils.toString(response.getEntity());
        Map<String, Object> result = mapper.readValue(responseBody, new TypeReference<>() {});
        assertThat("after_submit_callback_response should be present",
            result.containsKey("after_submit_callback_response"), is(true));
        @SuppressWarnings("unchecked")
        Map<String, Object> afterSubmit = (Map<String, Object>) result.get("after_submit_callback_response");

        assertThat(afterSubmit.get("confirmation_header"),
            equalTo(SubmittedConfirmationCallback.CONFIRMATION_HEADER));
        assertThat(afterSubmit.get("confirmation_body"),
            equalTo(SubmittedConfirmationCallback.CONFIRMATION_BODY));
        assertThat(result.get("callback_response_status_code"), equalTo(200));
        assertThat(result.get("callback_response_status"), equalTo("CALLBACK_COMPLETED"));
    }

    @Order(13)
    @Test
    public void testEventSubmissionIsIdempotent() throws Exception {
        var firstEvent = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(), String.valueOf(caseRef), "caseworker-add-note").getToken();

        var data = Map.of("note", "Test idempotence note should only appear once");
        var e = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            "caseworker-add-note",
            data,
            firstEvent);
        String sql = "SELECT count(*) FROM case_notes";
        Integer initialCount = db.queryForObject(sql, Map.of(), Integer.class);
        var response = HttpClientBuilder.create().build().execute(e);
        // Resubmit the same event a second time which should have no effect.
        HttpClientBuilder.create().build().execute(e);
        Integer thirdCount = db.queryForObject(sql, Map.of(), Integer.class);
        assertThat("The note count should increment by exactly one.", thirdCount, equalTo(initialCount + 1));
    }

    @Order(14)
    @Test
    public void getEventHistory_ShouldReturnAllEventsWithCorrectState() throws Exception {
        String url = String.format("http://localhost:4452/internal/cases/%s", caseRef);

        var get = buildRequest("TEST_CASE_WORKER_USER@mailinator.com", url, HttpGet::new);
        withCcdAccept(get, ACCEPT_UI_CASE_VIEW);

        var response = HttpClientBuilder.create().build().execute(get);

        Map<String, Object> result = mapper.readValue(EntityUtils.toString(response.getEntity()), new TypeReference<>() {});

        assertThat(response.getStatusLine().getStatusCode(), equalTo(200));

        List auditEvents = (List) result.get("events");
        assertThat("Incorrect number of events found", auditEvents.size(), equalTo(8));

        // Get the oldest event (the creation event), which is the last in the list
        var firstEvent = (Map) auditEvents.get(auditEvents.size() - 1);
        assertThat("First event should be in the 'Submitted' state", firstEvent.get("state_id"), equalTo("Submitted"));
        assertThat("First event should have the state name 'Submitted'", firstEvent.get("state_name"), equalTo("Submitted"));

        this.firstEventId = Long.valueOf(firstEvent.get("id").toString());
    }

    @Order(15)
    @Test
    public void getCaseEventById() throws Exception {
        // 1. Build the request URL with the stored caseRef and firstEventId
        final String url = "http://localhost:4452/internal/cases/" + caseRef + "/events/" + firstEventId;
        var get = buildRequest("TEST_CASE_WORKER_USER@mailinator.com", url, HttpGet::new);

        // 2. Add required headers
        withCcdAccept(get, ACCEPT_UI_EVENT_VIEW);

        // 3. Execute the request
        var response = HttpClientBuilder.create().build().execute(get);
        String responseBody = EntityUtils.toString(response.getEntity());

        // 4. Assert status code
        assertEquals(200, response.getStatusLine().getStatusCode(), "Expected HTTP 200 OK");

        // 5. Deserialize and assert the response body
        Map<String, Object> result = mapper.readValue(responseBody, new TypeReference<>() {});
        assertThat(result.get("case_id"), equalTo(String.valueOf(caseRef)));

        Map event = (Map) result.get("event");
        assertNotNull(event, "Event object should not be null");

        // The 'id' in the event object is the event's internal ID, which is what we queried for
        assertThat(((Number)event.get("id")).longValue(), equalTo(firstEventId));
        // The 'event_id' is the string identifier from the definition
        assertThat(event.get("event_id"), equalTo("create-test-application"));
        assertThat(event.get("event_name"), equalTo("Create test case"));

        var persistenceGet = new HttpGet(
            SERVICE_BASE_URL + "/ccd-persistence/cases/" + caseRef + "/history/" + firstEventId);

        try (var httpClient = HttpClientBuilder.create().build();
             var persistenceResponse = httpClient.execute(persistenceGet)) {
            assertThat(persistenceResponse.getStatusLine().getStatusCode(), equalTo(200));

            Map<String, Object> persistenceResult = mapper.readValue(
                EntityUtils.toString(persistenceResponse.getEntity()), new TypeReference<>() {});
            Map persistenceEvent = (Map) persistenceResult.get("event");
            assertThat(persistenceEvent.get("data"), instanceOf(Map.class));
            assertThat(((Map) persistenceEvent.get("data")).get("applicationType"), equalTo("soleApplication"));
            assertThat(persistenceEvent.get("data_classification"), instanceOf(Map.class));
        }
    }

    @SneakyThrows
    @Order(16)
    @Test
    public void callbackSignificantItemIsReturnedInEventHistory() {
        String user = "TEST_CASE_WORKER_USER@mailinator.com";
        var start = ccdApi.startEvent(
            getAuthorisation(user),
            getServiceAuth(),
            String.valueOf(caseRef),
            CaseworkerSignificantItem.EVENT_ID);

        var request = prepareEventRequestWithToken(
            user,
            CaseworkerSignificantItem.EVENT_ID,
            Map.of("note", "Significant item test"),
            start.getToken());

        var response = HttpClientBuilder.create().build().execute(request);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(201));

        var submittedEvent = getLatestAuditEvent(user, caseRef, CaseworkerSignificantItem.EVENT_ID);
        var significantItem = significantItemFrom(submittedEvent);

        assertThat(significantItem.get("type"), equalTo("DOCUMENT"));
        assertThat(significantItem.get("description"), equalTo(CaseworkerSignificantItem.DESCRIPTION));
        assertThat(significantItem.get("url"), equalTo(CaseworkerSignificantItem.URL));
    }

    @SneakyThrows
    @Order(17)
    @Test
    public void testSubmittedCallback() {
        var token = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(), String.valueOf(caseRef), FailingSubmittedCallback.class.getSimpleName()).getToken();

        var body = Map.of(
            "data", Map.of(
                "note", "Test!"
            ),
            "event", Map.of(
                "id", FailingSubmittedCallback.class.getSimpleName(),
                "summary", "summary",
                "description", "description"
            ),
            "event_token", token,
            "ignore_warning", false
        );

        var e = buildRequest(
            "TEST_CASE_WORKER_USER@mailinator.com",
            BASE_URL + "/cases/" + caseRef + "/events",
            HttpPost::new);
        withCcdAccept(e, ACCEPT_CREATE_EVENT);

        e.setEntity(new StringEntity(mapper.writeValueAsString(body), ContentType.APPLICATION_JSON));
        var response = HttpClientBuilder.create().build().execute(e);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(201));
        assertThat(FailingSubmittedCallback.callbackAttempts, equalTo(3));
    }

    @SneakyThrows
    @Order(18)
    @Test
    public void duplicateSubmittedCallbackShouldNotReRun() {
        // Reset counter on existing failing submitted callback
        FailingSubmittedCallback.callbackAttempts = 0;

        // Obtain a single event token and reuse it for both submissions
        var token = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(), String.valueOf(caseRef), FailingSubmittedCallback.class.getSimpleName()).getToken();

        var body = Map.of(
            "data", Map.of(
                "note", "dup-submitted-callback-test"
            ),
            "event", Map.of(
                "id", FailingSubmittedCallback.class.getSimpleName(),
                "summary", "summary",
                "description", "description"
            ),
            "event_token", token,
            "ignore_warning", false
        );

        var req1 = buildRequest(
            "TEST_CASE_WORKER_USER@mailinator.com",
            BASE_URL + "/cases/" + caseRef + "/events",
            HttpPost::new);
        withCcdAccept(req1, ACCEPT_CREATE_EVENT);

        req1.setEntity(new StringEntity(mapper.writeValueAsString(body), ContentType.APPLICATION_JSON));
        var resp1 = HttpClientBuilder.create().build().execute(req1);
        assertThat(resp1.getStatusLine().getStatusCode(), equalTo(201));

        // Second submission with the SAME event token (duplicate request)
        var req2 = buildRequest(
            "TEST_CASE_WORKER_USER@mailinator.com",
            BASE_URL + "/cases/" + caseRef + "/events",
            HttpPost::new);
        withCcdAccept(req2, ACCEPT_CREATE_EVENT);
        req2.setEntity(new StringEntity(mapper.writeValueAsString(body), ContentType.APPLICATION_JSON));
        var resp2 = HttpClientBuilder.create().build().execute(req2);
        assertThat(resp2.getStatusLine().getStatusCode(), equalTo(201));

        // Desired behaviour: only initial 3 attempts (from retry policy), not run again on duplicate
        assertThat("Submitted callback must not re-run for duplicate request",
            FailingSubmittedCallback.callbackAttempts, equalTo(3));
    }

    @SneakyThrows
    @Order(17)
    @Test
    public void testPublishingToMessageOutbox() {
        db.update("DELETE FROM ccd.message_queue_candidates", Map.of());
        clearInvocations(jmsTemplate);
        String projectedNote = "Test note 0";

        var token = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(), String.valueOf(caseRef), PublishedEvent.class.getSimpleName()).getToken();

        var body = Map.of(
            "data", Map.of(
                "note", "Test!"
            ),
            "event", Map.of(
                "id", PublishedEvent.class.getSimpleName(),
                "summary", "summary",
                "description", "description"
            ),
            "event_token", token,
            "ignore_warning", false
        );

        var e = buildRequest(
            "TEST_CASE_WORKER_USER@mailinator.com",
            BASE_URL + "/cases/" + caseRef + "/events",
            HttpPost::new);
        withCcdAccept(e, ACCEPT_CREATE_EVENT);

        e.setEntity(new StringEntity(mapper.writeValueAsString(body), ContentType.APPLICATION_JSON));
        var response = HttpClientBuilder.create().build().execute(e);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(201));

        Integer totalMessages = db.queryForObject("SELECT count(*) FROM ccd.message_queue_candidates", Map.of(), Integer.class);
        assertThat(totalMessages, equalTo(1));

        String messageCheck = """
            SELECT message_information::text
             FROM ccd.message_queue_candidates
             WHERE reference = :caseReference
             """;

        String messageInformation = db.queryForObject(
            messageCheck,
            Map.of("caseReference", caseRef),
            String.class
        );
        JsonNode publishedData = mapper.readTree(messageInformation)
            .path("AdditionalData")
            .path("Data");
        assertThat(publishedData.path("note").isNull(), is(true));
        assertThat(StreamSupport.stream(publishedData.path("notes").spliterator(), false)
            .anyMatch(value -> projectedNote.equals(value.path("value").path("note").asText())), is(true));

        // Verify the EventTimeStamp from the JSON blob
        String timestampCheckSql = """
            SELECT message_information->>'EventTimeStamp'
             FROM ccd.message_queue_candidates
             WHERE reference = :caseReference """;
        String retrievedTimestampStr = db.queryForObject(timestampCheckSql, Map.of("caseReference", caseRef), String.class);
        assertThat(retrievedTimestampStr, is(notNullValue()));
        // Validate it's a parsable timestamp and it is recent
        LocalDateTime eventTimestamp = LocalDateTime.parse(retrievedTimestampStr);
        assertThat(eventTimestamp, is(greaterThan(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1))));

        ArgumentCaptor<JsonNode> payloadCaptor = ArgumentCaptor.forClass(JsonNode.class);
        ArgumentCaptor<MessagePostProcessor> postProcessorCaptor = ArgumentCaptor.forClass(MessagePostProcessor.class);

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
            verify(jmsTemplate, atLeastOnce()).convertAndSend(eq("ccd-case-events-test"), payloadCaptor.capture(), postProcessorCaptor.capture())
        );

        JsonNode payload = payloadCaptor.getValue();
        JsonNode publishedPayloadData = payload.path("AdditionalData").path("Data");
        assertThat(publishedPayloadData.path("note").isNull(), is(true));
        assertThat(StreamSupport.stream(publishedPayloadData.path("notes").spliterator(), false)
            .anyMatch(value -> projectedNote.equals(value.path("value").path("note").asText())), is(true));

        Map<String, String> capturedProperties = new HashMap<>();
        Message jmsMessage = mock(Message.class);
        doAnswer(invocation -> {
            capturedProperties.put(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(jmsMessage).setStringProperty(anyString(), anyString());

        postProcessorCaptor.getValue().postProcessMessage(jmsMessage);

        assertThat(capturedProperties.get("case_id"), equalTo(String.valueOf(caseRef)));
        assertThat(capturedProperties.get("case_type_id"), equalTo(NoFaultDivorce.getCaseType()));
        assertThat(capturedProperties.get("event_id"), equalTo(PublishedEvent.class.getSimpleName()));

        var publishedTimestamp = db.queryForObject(
            "SELECT published FROM ccd.message_queue_candidates WHERE reference = :caseReference ORDER BY id DESC LIMIT 1",
            Map.of("caseReference", caseRef),
            LocalDateTime.class
        );
        assertThat(publishedTimestamp, is(notNullValue()));
    }

    @SneakyThrows
    @Order(19)
    @Test
    public void apiFirstTaskShouldBeCreatedViaOutboxAndPoller() {
        db.update("DELETE FROM ccd.task_outbox", Map.of());

        var startEvent = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            String.valueOf(caseRef),
            API_FIRST_TASK_EVENT_ID
        );

        var request = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            API_FIRST_TASK_EVENT_ID,
            Map.of("note", "api-first-task"),
            startEvent.getToken()
        );

        var response = HttpClientBuilder.create().build().execute(request);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(201));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            Integer count = db.queryForObject("SELECT count(*) FROM ccd.task_outbox", Map.of(), Integer.class);
            assertThat(count, equalTo(1));
        });

        Map<String, Object> outboxRow = db.queryForMap(
            "SELECT case_id, status FROM ccd.task_outbox ORDER BY id DESC LIMIT 1",
            Map.of()
        );
        String outboxCaseId = String.valueOf(outboxRow.get("case_id"));
        assertThat(outboxCaseId, is(notNullValue()));

        String payloadTaskId = db.queryForObject(
            "SELECT coalesce(payload->'task'->>'task_id', payload->'task'->>'external_task_id')"
                + " FROM ccd.task_outbox ORDER BY id DESC LIMIT 1",
            Map.of(),
            String.class
        );
        assertThat(payloadTaskId, is(notNullValue()));
        assertThat(payloadTaskId.isBlank(), is(false));
        apiFirstTaskId = payloadTaskId;

        String payloadCaseId = db.queryForObject(
            "SELECT payload->'task'->>'case_id' FROM ccd.task_outbox ORDER BY id DESC LIMIT 1",
            Map.of(),
            String.class
        );
        assertThat(payloadCaseId, equalTo(String.valueOf(caseRef)));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            Map<String, Object> processed = queryCurrentOutboxRow(outboxCaseId);
            assertThat(processed.get("status"), equalTo("PROCESSED"));
            assertThat(
                ((Number) processed.get("last_response_code")).intValue(),
                anyOf(equalTo(200), equalTo(201), equalTo(204))
            );
        });
    }

  @SneakyThrows
  @Order(21)
  @Test
  public void apiFirstTaskShouldReturn400WhenMissingMandatoryField() {
    db.update("DELETE FROM ccd.task_outbox", Map.of());

    var startEvent = ccdApi.startEvent(
      getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
      getServiceAuth(),
      String.valueOf(caseRef),
      ReturnErrorWhenCreateAPIFirstTask.class.getSimpleName()
    );

    var request = prepareEventRequestWithToken(
      "TEST_CASE_WORKER_USER@mailinator.com",
      ReturnErrorWhenCreateAPIFirstTask.class.getSimpleName(),
      Map.of("note", "api-first-task"),
      startEvent.getToken()
    );

    var response = HttpClientBuilder.create().build().execute(request);
    assertThat(response.getStatusLine().getStatusCode(), equalTo(201));

    await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
      Integer count = db.queryForObject("SELECT count(*) FROM ccd.task_outbox", Map.of(), Integer.class);
      assertThat(count, equalTo(1));
    });

    Map<String, Object> outboxRow = db.queryForMap(
      "SELECT case_id, status FROM ccd.task_outbox ORDER BY id DESC LIMIT 1",
      Map.of()
    );
    String outboxCaseId = String.valueOf(outboxRow.get("case_id"));
    assertThat(outboxCaseId, is(notNullValue()));

    String payloadTaskId = db.queryForObject(
      "SELECT coalesce(payload->'task'->>'task_id', payload->'task'->>'external_task_id')"
        + " FROM ccd.task_outbox ORDER BY id DESC LIMIT 1",
      Map.of(),
      String.class
    );
    assertThat(payloadTaskId, is(notNullValue()));
    assertThat(payloadTaskId.isBlank(), is(false));

    String payloadCaseId = db.queryForObject(
      "SELECT payload->'task'->>'case_id' FROM ccd.task_outbox ORDER BY id DESC LIMIT 1",
      Map.of(),
      String.class
    );
    assertThat(payloadCaseId, equalTo(String.valueOf(caseRef)));

    await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
      Map<String, Object> processed = queryCurrentOutboxRow(outboxCaseId);
      assertThat(processed.get("status"), equalTo("FAILED"));
      // The poller records a failure only for a non-2xx response, so a FAILED row with 200 is itself a bug.
      assertThat(((Number) processed.get("last_response_code")).intValue(), equalTo(400));
    });
  }

  @SneakyThrows
  @Order(20)
  @Test
  public void apiFirstTaskShouldBeVisibleInWorkAllocationSearch() {
    String user = "TEST_CASE_WORKER_USER@mailinator.com";
    String authHeader = getIdamAccessTokenFromSimulator(user, "password");
    Map<String, Object> searchRequest = Map.of(
      "search_parameters", List.of(Map.of(
        "key", "jurisdiction",
        "operator", "IN",
        "values", List.of(NoFaultDivorce.JURISDICTION)
      ), Map.of(
        "key", "location",
        "operator", "IN",
        // XUI uses the refdata stub location (336559) for available tasks; keep in sync with
        // https://github.com/hmcts/dtsse-ccd-config-generator/blob/master/test-projects/e2e/src/main/java/uk/gov/hmcts/divorce/stubs/RefDataStubController.java#L16
        "values", List.of("336559")
      ), Map.of(
        "key", "case_id",
        "operator", "IN",
        "values", List.of(String.valueOf(caseRef))
      )),
      "sorting_parameters", List.of(),
      "request_context", "AVAILABLE_TASKS"
    );

    await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
      try (CloseableHttpClient client = HttpClientBuilder.create().build()) {
        HttpPost request = new HttpPost(TASK_MANAGEMENT_BASE_URL + "/task");
        request.addHeader("Content-Type", "application/json");
        request.addHeader("ServiceAuthorization", cftlib().generateDummyS2SToken("xui_webapp"));
        request.addHeader("Authorization", authHeader);
        request.setEntity(new StringEntity(mapper.writeValueAsString(searchRequest), ContentType.APPLICATION_JSON));

        try (CloseableHttpResponse response = client.execute(request)) {
          int status = response.getStatusLine().getStatusCode();
          assertThat(status, equalTo(200));

          String responseBody = EntityUtils.toString(response.getEntity());
          JsonNode payload = mapper.readTree(responseBody);
          JsonNode tasks = payload.path("tasks");

          String matchingTaskId = tasks.isArray()
            ? StreamSupport.stream(tasks.spliterator(), false)
            .filter(task -> String.valueOf(caseRef).equals(task.path("case_id").asText("")))
            .map(task -> task.path("id").asText(""))
            .filter(taskId -> !taskId.isBlank())
            .findFirst()
            .orElse("")
            : "";
          waTaskId = matchingTaskId.isBlank() ? null : matchingTaskId;
          boolean hasTask = waTaskId != null;
          assertThat("Expected case id " + caseRef + " in response: " + responseBody,
            hasTask, is(true));
        }
      }
    });
    }

    @SneakyThrows
    @Order(21)
    @Test
    public void apiFirstTasksIsClaimable() {
        String user = "TEST_CASE_WORKER_USER@mailinator.com";
        String authHeader = getIdamAccessTokenFromSimulator(user, "password");
        String taskId = waTaskId;
        assertThat("Task id should be captured from work allocation search", taskId, is(notNullValue()));
        assertThat("Task id should be captured from work allocation search", taskId.isBlank(), is(false));

        try (CloseableHttpClient client = HttpClientBuilder.create().build()) {
            HttpPost claim = new HttpPost(TASK_MANAGEMENT_BASE_URL + "/task/" + taskId + "/claim");
            claim.addHeader("Content-Type", "application/json");
            claim.addHeader("ServiceAuthorization", cftlib().generateDummyS2SToken("xui_webapp"));
            claim.addHeader("Authorization", authHeader);
            claim.setEntity(new StringEntity("{}", ContentType.APPLICATION_JSON));

            try (CloseableHttpResponse response = client.execute(claim)) {
                int status = response.getStatusLine().getStatusCode();
                String responseBody = response.getEntity() != null
                    ? EntityUtils.toString(response.getEntity())
                    : null;
                assertThat("Claim response (expected 204): status=" + status + ", body=" + responseBody,
                    status, equalTo(204));
            }
        }
    }

    @SneakyThrows
    @Order(29)
    @Test
    public void taskShouldCompleteViaOutboxPoller() {
        long caseId = createAdditionalCase("TEST_SOLICITOR@mailinator.com");
        db.update(
            "DELETE FROM ccd.task_outbox WHERE case_id = CAST(:caseId AS bigint)",
            Map.of("caseId", String.valueOf(caseId))
        );

        var startCreate = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            String.valueOf(caseId),
            API_FIRST_TASK_EVENT_ID
        );
        var createRequest = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            API_FIRST_TASK_EVENT_ID,
            Map.of("note", "api-first-task"),
            startCreate.getToken(),
            caseId
        );
        var createResponse = HttpClientBuilder.create().build().execute(createRequest);
        assertThat(createResponse.getStatusLine().getStatusCode(), equalTo(201));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            Map<String, Object> processed = queryLatestCurrentOutboxRow(String.valueOf(caseId), TaskAction.INITIATE);
            assertThat(processed.get("status"), equalTo("PROCESSED"));
            Object responseCode = processed.get("last_response_code");
            assertThat(responseCode, is(notNullValue()));
            assertThat(((Number) responseCode).intValue(), anyOf(equalTo(200), equalTo(201), equalTo(204)));
        });

        var startComplete = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            String.valueOf(caseId),
            API_FIRST_TASK_COMPLETE_EVENT_ID
        );
        var completeRequest = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            API_FIRST_TASK_COMPLETE_EVENT_ID,
            Map.of("note", "api-first-complete"),
            startComplete.getToken(),
            caseId
        );
        var completeResponse = HttpClientBuilder.create().build().execute(completeRequest);
        assertThat(completeResponse.getStatusLine().getStatusCode(), equalTo(201));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            Map<String, Object> processed = queryLatestCurrentOutboxRow(String.valueOf(caseId), TaskAction.COMPLETE);
            assertThat(processed.get("status"), equalTo("PROCESSED"));
            Object responseCode = processed.get("last_response_code");
            assertThat(responseCode, is(notNullValue()));
            assertThat(((Number) responseCode).intValue(), anyOf(equalTo(200), equalTo(201), equalTo(204)));
        });
    }

    @SneakyThrows
    @Order(30)
    @Test
    public void taskShouldCancelViaOutboxPoller() {
        long caseId = createAdditionalCase("TEST_SOLICITOR@mailinator.com");
        db.update(
            "DELETE FROM ccd.task_outbox WHERE case_id = CAST(:caseId AS bigint)",
            Map.of("caseId", String.valueOf(caseId))
        );

        var startCreate = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            String.valueOf(caseId),
            API_FIRST_TASK_EVENT_ID
        );
        var createRequest = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            API_FIRST_TASK_EVENT_ID,
            Map.of("note", "api-first-task"),
            startCreate.getToken(),
            caseId
        );
        var createResponse = HttpClientBuilder.create().build().execute(createRequest);
        assertThat(createResponse.getStatusLine().getStatusCode(), equalTo(201));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            Map<String, Object> processed = queryLatestCurrentOutboxRow(String.valueOf(caseId), TaskAction.INITIATE);
            assertThat(processed.get("status"), equalTo("PROCESSED"));
            Object responseCode = processed.get("last_response_code");
            assertThat(responseCode, is(notNullValue()));
            assertThat(((Number) responseCode).intValue(), anyOf(equalTo(200), equalTo(201), equalTo(204)));
        });

        var startCancel = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            String.valueOf(caseId),
            API_FIRST_TASK_CANCEL_EVENT_ID
        );
        var cancelRequest = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            API_FIRST_TASK_CANCEL_EVENT_ID,
            Map.of("note", "api-first-cancel"),
            startCancel.getToken(),
            caseId
        );
        var cancelResponse = HttpClientBuilder.create().build().execute(cancelRequest);
        assertThat(cancelResponse.getStatusLine().getStatusCode(), equalTo(201));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            Map<String, Object> processed = queryLatestCurrentOutboxRow(String.valueOf(caseId), TaskAction.CANCEL);
            assertThat(processed.get("status"), equalTo("PROCESSED"));
            Object responseCode = processed.get("last_response_code");
            assertThat(responseCode, is(notNullValue()));
            assertThat(((Number) responseCode).intValue(), anyOf(equalTo(200), equalTo(201), equalTo(204)));
        });
    }

    @SneakyThrows
    @Order(31)
    @Test
    public void taskShouldReconfigureViaOutboxPoller() {
        long caseId = createAdditionalCase("TEST_SOLICITOR@mailinator.com");
        db.update(
            "DELETE FROM ccd.task_outbox WHERE case_id = CAST(:caseId AS bigint)",
            Map.of("caseId", String.valueOf(caseId))
        );

        var startCreate = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            String.valueOf(caseId),
            API_FIRST_TASK_EVENT_ID
        );
        var createRequest = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            API_FIRST_TASK_EVENT_ID,
            Map.of("note", "api-first-task"),
            startCreate.getToken(),
            caseId
        );
        var createResponse = HttpClientBuilder.create().build().execute(createRequest);
        assertThat(createResponse.getStatusLine().getStatusCode(), equalTo(201));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            Map<String, Object> processed = queryLatestCurrentOutboxRow(String.valueOf(caseId), TaskAction.INITIATE);
            assertThat(processed.get("status"), equalTo("PROCESSED"));
            Object responseCode = processed.get("last_response_code");
            assertThat(responseCode, is(notNullValue()));
            assertThat(((Number) responseCode).intValue(), anyOf(equalTo(200), equalTo(201), equalTo(204)));
        });

        var startReconfigure = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            String.valueOf(caseId),
            API_FIRST_TASK_RECONFIGURE_EVENT_ID
        );
        var reconfigureRequest = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            API_FIRST_TASK_RECONFIGURE_EVENT_ID,
            Map.of("note", "api-first-reconfigure"),
            startReconfigure.getToken(),
            caseId
        );
        var reconfigureResponse = HttpClientBuilder.create().build().execute(reconfigureRequest);
        assertThat(reconfigureResponse.getStatusLine().getStatusCode(), equalTo(201));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            Map<String, Object> processed = queryLatestCurrentOutboxRow(String.valueOf(caseId), TaskAction.RECONFIGURE);
            assertThat(processed.get("status"), equalTo("PROCESSED"));
            Object responseCode = processed.get("last_response_code");
            assertThat(responseCode, is(notNullValue()));
            assertThat(((Number) responseCode).intValue(), equalTo(200));
        });
    }

    @SneakyThrows
    @Order(32)
    @Test
    public void taskInitiationShouldRespectDelayRulesViaOutbox() {
        long caseId = createAdditionalCase("TEST_SOLICITOR@mailinator.com");
        String caseIdValue = String.valueOf(caseId);
        db.update(
            "DELETE FROM ccd.task_outbox WHERE case_id = CAST(:caseId AS bigint)",
            Map.of("caseId", caseIdValue)
        );

        LocalDateTime submittedAt = LocalDateTime.now(ZoneOffset.UTC);

        var startCreate = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            caseIdValue,
            API_FIRST_TASK_DELAYED_EVENT_ID
        );
        var delayedCreateRequest = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            API_FIRST_TASK_DELAYED_EVENT_ID,
            Map.of("note", "api-first-task-delayed"),
            startCreate.getToken(),
            caseId
        );
        var delayedCreateResponse = HttpClientBuilder.create().build().execute(delayedCreateRequest);
        assertThat(delayedCreateResponse.getStatusLine().getStatusCode(), equalTo(201));

        Map<String, Object> queued = await().atMost(Duration.ofSeconds(20)).until(
            () -> db.queryForMap(
                "SELECT status, next_attempt_at FROM ccd.task_outbox"
                    + " WHERE case_id = CAST(:caseId AS bigint)"
                    + " AND requested_action = :action::ccd.task_action ORDER BY id DESC LIMIT 1",
                Map.of("caseId", caseIdValue, "action", TaskAction.INITIATE.getId())
            ),
            row -> row.get("next_attempt_at") != null
        );

        Object nextAttemptAtRaw = queued.get("next_attempt_at");
        LocalDateTime nextAttemptAt = nextAttemptAtRaw instanceof LocalDateTime dateTime
            ? dateTime
            : ((Timestamp) nextAttemptAtRaw).toLocalDateTime();
        assertThat(nextAttemptAt, is(notNullValue()));
        assertThat(nextAttemptAt.isAfter(submittedAt.plusMinutes(30)), is(true));

        Map<String, Object> statusRow = db.queryForMap(
            "SELECT status FROM ccd.task_outbox"
                + " WHERE case_id = CAST(:caseId AS bigint)"
                + " AND requested_action = :action::ccd.task_action ORDER BY id DESC LIMIT 1",
            Map.of("caseId", caseIdValue, "action", TaskAction.INITIATE.getId())
        );
        assertThat(statusRow.get("status"), equalTo("NEW"));

        db.update(
            "UPDATE ccd.task_outbox SET next_attempt_at = NOW() - INTERVAL '1 second'"
                + " WHERE case_id = CAST(:caseId AS bigint)"
                + " AND requested_action = :action::ccd.task_action",
            Map.of("caseId", caseIdValue, "action", TaskAction.INITIATE.getId())
        );

        await().atMost(Duration.ofSeconds(45)).untilAsserted(() -> {
            Map<String, Object> processed = queryLatestCurrentOutboxRow(caseIdValue, TaskAction.INITIATE);
            assertThat(processed.get("status"), equalTo("PROCESSED"));
            Object responseCode = processed.get("last_response_code");
            assertThat(responseCode, is(notNullValue()));
            assertThat(((Number) responseCode).intValue(), anyOf(equalTo(200), equalTo(201), equalTo(204)));
        });
    }

    @SneakyThrows
    @Order(33)
    @Test
    public void taskRecordShouldBeMarkedProcessedWhenNoTasksToTerminateAreReturned() {
        long caseId = createAdditionalCase("TEST_SOLICITOR@mailinator.com");
        String caseIdValue = String.valueOf(caseId);
        db.update(
            "DELETE FROM ccd.task_outbox WHERE case_id = CAST(:caseId AS bigint)",
            Map.of("caseId", caseIdValue)
        );

        var startComplete = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            caseIdValue,
            API_FIRST_TASK_COMPLETE_EVENT_ID
        );
        var completeRequest = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            API_FIRST_TASK_COMPLETE_EVENT_ID,
            Map.of("note", "api-first-complete-no-tasks"),
            startComplete.getToken(),
            caseId
        );
        var completeResponse = HttpClientBuilder.create().build().execute(completeRequest);
        assertThat(completeResponse.getStatusLine().getStatusCode(), equalTo(201));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            Map<String, Object> processed = queryLatestCurrentOutboxRow(caseIdValue, TaskAction.COMPLETE);
            assertThat(processed.get("status"), equalTo("PROCESSED"));
            Object responseCode = processed.get("last_response_code");
            assertThat(responseCode, is(notNullValue()));
            assertThat(((Number) responseCode).intValue(), equalTo(200));
        });
    }

    @SneakyThrows
    @Order(18)
    @Test
    public void testReturnErrorWhenCreateTestCase() {
        log.info("Testing that a case create that returns errors is rolled back in CCD");

        var initialPointerCount = getDataStoreCasePointerCount();

        // 1. Get initial case count from CCD database
        String sql = "SELECT count(*) FROM ccd.case_data";
        Integer initialCaseCount = db.queryForObject(sql, Map.of(), Integer.class);
        assertNotNull(initialCaseCount);

        // 2. Start the event to get a valid event token
        var start = ccdApi.startCase(getAuthorisation("TEST_SOLICITOR@mailinator.com"),
            getServiceAuth(),
            NoFaultDivorce.getCaseType(),
            ReturnErrorWhenCreateTestCase.class.getSimpleName());
        var token = start.getToken();

        // 3. Construct the request body for the event that is designed to fail
        var body = Map.of(
            "data", Map.of(
                "applicationType", "soleApplication" // Mandatory field as per event definition
            ),
            "event", Map.of(
                "id", ReturnErrorWhenCreateTestCase.class.getSimpleName(),
                "summary", "Test summary for failing case creation",
                "description", "Testing rollback of case pointer"
            ),
            "event_token", token,
            "ignore_warning", false
        );

        // 4. Build and execute the POST request to submit the case
        var createCaseRequest = buildRequest(
            "TEST_SOLICITOR@mailinator.com",
            BASE_URL + "/data/case-types/" + NoFaultDivorce.getCaseType() + "/cases?ignore-warning=false",
            HttpPost::new);
        withCcdAccept(createCaseRequest, ACCEPT_CREATE_CASE);
        createCaseRequest.setEntity(new StringEntity(mapper.writeValueAsString(body), ContentType.APPLICATION_JSON));
        var response = HttpClientBuilder.create().build().execute(createCaseRequest);

        // 5. Assert the response indicates failure with the correct error
        assertThat("Expected HTTP 422 Unprocessable Entity",
            response.getStatusLine().getStatusCode(), equalTo(422));

        Integer finalCaseCount = db.queryForObject(sql, Map.of(), Integer.class);
        assertThat("Case count should not increment on failed submission", finalCaseCount, equalTo(initialCaseCount));

        var finalPointerCount = getDataStoreCasePointerCount();
        assertThat("Case pointer count should not increment on failed submission", finalPointerCount, equalTo(initialPointerCount));
    }

    @SneakyThrows
    private int getDataStoreCasePointerCount() {
        String sql = "SELECT COUNT(*) FROM case_data";
        int caseCount = 0;

        try (Connection dataStoredb = super.cftlib().getConnection(Database.Datastore);
             PreparedStatement statement = dataStoredb.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {

            if (rs.next()) {
                caseCount = rs.getInt(1);
            }
        }
        return caseCount;
    }

    @SneakyThrows
    private Boolean caseAppearsInSearch() {
        var request = buildRequest(
            "TEST_CASE_WORKER_USER@mailinator.com",
            BASE_URL + "/data/internal/searchCases?ctid=" + NoFaultDivorce.getCaseType() + "&page=1",
            HttpPost::new);
        var query = String.format("""
            {
              "native_es_query":{
                "from":0,
                "query":{
                  "bool":{
                    "filter":[
                      {"term":{"reference":%d}}
                    ]
                  }
                },
                "size":25
              },
              "supplementary_data":["*"]
            }
            """, caseRef);
        request.setEntity(new StringEntity(query, ContentType.APPLICATION_JSON));
        var response = HttpClientBuilder.create().build().execute(request);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(200));
        var r = mapper.readValue(EntityUtils.toString(response.getEntity()), Map.class);
        var aCase = (Map) ((List)r.get("cases")).get(0);
        var fields = (Map) aCase.get("fields");
        assertThat(fields.get("applicant1FirstName"), equalTo("app1_first_name"));
        assertThat(fields.get("applicant2FirstName"), equalTo("app2_first_name"));
        assertThat(((List)fields.get("notes")).size(), equalTo(4));

        assertThat(fields.get("[LAST_MODIFIED_DATE]"), notNullValue());
        assertThat(fields.get("[LAST_STATE_MODIFIED_DATE]"), notNullValue());

        return true;
    }

    private long createAdditionalCase(String solicitorEmail) throws Exception {
        var start = ccdApi.startCase(
            getAuthorisation(solicitorEmail),
            getServiceAuth(),
            NoFaultDivorce.getCaseType(),
            "create-test-application");

        var body = Map.of(
            "data", Map.of(
                "applicationType", "soleApplication",
                "applicant1SolicitorRepresented", "No",
                "applicant2SolicitorRepresented", "No"
            ),
            "event", Map.of(
                "id", "create-test-application",
                "summary", "",
                "description", ""
            ),
            "event_token", start.getToken(),
            "ignore_warning", false,
            "supplementary_data_request", Map.of(
                "$set", Map.of(
                    "orgs_assigned_users.organisationA", 22,
                    "baz", "qux"
                ),
                "$inc", Map.of(
                    "orgs_assigned_users.organisationB", -4,
                    "foo", 5
                )
            )
        );

        var createCase = buildRequest(
            solicitorEmail,
            BASE_URL + "/data/case-types/" + NoFaultDivorce.getCaseType() + "/cases?ignore-warning=false",
            HttpPost::new);
        withCcdAccept(createCase, ACCEPT_CREATE_CASE);
        createCase.setEntity(new StringEntity(mapper.writeValueAsString(body), ContentType.APPLICATION_JSON));

        var response = HttpClientBuilder.create().build().execute(createCase);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(201));

        var responseBody = EntityUtils.toString(response.getEntity());
        Map<String, Object> createdCase = mapper.readValue(responseBody, new TypeReference<>() {});
        return Long.parseLong((String) createdCase.get("id"));
    }

    private List<Map<String, Object>> buildCaseLinksPayload(long... caseReferences) {
        return Arrays.stream(caseReferences)
            .mapToObj(ref -> Map.<String, Object>of(
                "id", UUID.randomUUID().toString(),
                "value", Map.of(
                    "CaseReference", formatCaseReference(ref),
                    "CaseType", NoFaultDivorce.getCaseType()
                )
            ))
            .toList();
    }

    private void submitCaseLinksUpdate(List<Map<String, Object>> caseLinksPayload, String note) throws Exception {
        String user = "TEST_CASE_WORKER_USER@mailinator.com";
        String userToken = getAuthorisation(user);
        String serviceToken = getServiceAuth();
        String userId = idam.getUserInfo(userToken).getUid();

        StartEventResponse start = ccdApi.startEventForCaseWorker(
            userToken,
            serviceToken,
            userId,
            NoFaultDivorce.JURISDICTION,
            NoFaultDivorce.getCaseType(),
            String.valueOf(caseRef),
            CaseworkerMaintainCaseLink.CASEWORKER_MAINTAIN_CASE_LINK
        );

        Map<String, Object> data = new HashMap<>(start.getCaseDetails().getData());
        data.put("caseLinks", caseLinksPayload);

        CaseDataContent content = CaseDataContent.builder()
            .eventToken(start.getToken())
            .event(Event.builder()
                .id(CaseworkerMaintainCaseLink.CASEWORKER_MAINTAIN_CASE_LINK)
                .summary(note)
                .description(note)
                .build())
            .data(data)
            .build();

        CaseDetails response = ccdApi.submitEventForCaseWorker(
            userToken,
            serviceToken,
            userId,
            NoFaultDivorce.JURISDICTION,
            NoFaultDivorce.getCaseType(),
            String.valueOf(caseRef),
            true,
            content
        );

        assertThat(response.getState(), notNullValue());
    }

    private String formatCaseReference(long reference) {
        return String.format("%016d", reference);
    }

    private List<CaseLinkRow> fetchCaseLinks(long caseReference) {
        String sql = """
            SELECT linked.reference AS linked_reference,
                   link.standard_link
              FROM case_link link
              JOIN case_data linked ON linked.id = link.linked_case_id
             WHERE link.case_id = (SELECT id FROM case_data WHERE reference = ?)
            """;

        List<CaseLinkRow> rows = new ArrayList<>();
        try (Connection connection = cftlib().getConnection(Database.Datastore);
             Statement schema = connection.createStatement()) {
            schema.execute("SET search_path TO public");
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setLong(1, caseReference);
                try (ResultSet rs = statement.executeQuery()) {
                    while (rs.next()) {
                        rows.add(new CaseLinkRow(rs.getLong("linked_reference"), rs.getBoolean("standard_link")));
                    }
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load case_link data", e);
        }
        return rows;
    }

    private void updateDueDate() throws Exception {
        updateDueDate("2020-01-01");
    }

    private void updateDueDate(String dueDate) throws Exception {
        var e = prepareEventRequest(
            "TEST_CASE_WORKER_USER@mailinator.com",
            "caseworker-update-due-date",
            Map.of("dueDate", dueDate)
        );
        var response = HttpClientBuilder.create().build().execute(e);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(201));
    }

    private static int noteCount = 0;
    private void addNote() throws Exception {
        var e = prepareEventRequest(
            "TEST_CASE_WORKER_USER@mailinator.com",
            "caseworker-add-note",
            Map.of("note", "Test note " + noteCount++)
        );
        var response = HttpClientBuilder.create().build().execute(e);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(201));
    }

    private String startNonConcurrentEvent() {
        return ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            String.valueOf(caseRef),
            DecentralisedCaseworkerAddNote.CASEWORKER_DECENTRALISED_ADD_NOTE
        ).getToken();
    }

    private int submitNonConcurrentEvent(String note, String token) throws IOException {
        var request = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            DecentralisedCaseworkerAddNote.CASEWORKER_DECENTRALISED_ADD_NOTE,
            Map.of("note", note),
            token
        );
        try (var client = HttpClientBuilder.create().build(); var response = client.execute(request)) {
            EntityUtils.consumeQuietly(response.getEntity());
            return response.getStatusLine().getStatusCode();
        }
    }

    private String startConcurrentAddNoteEvent() {
        return ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            String.valueOf(caseRef),
            DecentralisedCaseworkerAddNote.CONCURRENT_CASEWORKER_DECENTRALISED_ADD_NOTE
        ).getToken();
    }

    private int submitConcurrentEvent(String note, String token) throws IOException {
        var request = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            DecentralisedCaseworkerAddNote.CONCURRENT_CASEWORKER_DECENTRALISED_ADD_NOTE,
            Map.of("note", note),
            token
        );
        try (var client = HttpClientBuilder.create().build(); var response = client.execute(request)) {
            EntityUtils.consumeQuietly(response.getEntity());
            return response.getStatusLine().getStatusCode();
        }
    }

    private int noteRows(String note) {
        return db.queryForObject(
            "select count(*) from case_notes where reference = :reference and note = :note",
            Map.of("reference", caseRef, "note", note),
            Integer.class
        );
    }

    private Long caseDataRevision() {
        return db.queryForObject(
            "select case_revision from ccd.case_data where reference = :reference",
            Map.of("reference", caseRef),
            Long.class
        );
    }

    private Integer caseDataVersion() {
        return db.queryForObject(
            "select version from ccd.case_data where reference = :reference",
            Map.of("reference", caseRef),
            Integer.class
        );
    }

    private record CaseLinkRow(long linkedReference, boolean standardLink) { }

    private String getAuthorisation(String user) {
        return idam.getAccessToken(user, "");
    }

    @SneakyThrows
    private String getIdamAccessTokenFromSimulator(String user, String password) {
        String baseUrl = Optional.ofNullable(System.getenv("IDAM_API_BASEURL")).orElse("http://localhost:5062");
        String clientId = Optional.ofNullable(System.getenv("IDAM_CLIENT_ID")).orElse("divorce");
        String clientSecret = Optional.ofNullable(System.getenv("IDAM_CLIENT_SECRET")).orElse("123456");
        String tokenUrl = baseUrl + "/o/token";

        List<NameValuePair> params = List.of(
            new BasicNameValuePair("grant_type", "password"),
            new BasicNameValuePair("client_id", clientId),
            new BasicNameValuePair("client_secret", clientSecret),
            new BasicNameValuePair("username", user),
            new BasicNameValuePair("password", password),
            new BasicNameValuePair("scope", "openid profile roles")
        );

        var request = new HttpPost(tokenUrl);
        request.setHeader("Content-Type", "application/x-www-form-urlencoded");
        request.setEntity(new UrlEncodedFormEntity(params, StandardCharsets.UTF_8));

        var response = HttpClientBuilder.create().build().execute(request);
        try {
            int status = response.getStatusLine().getStatusCode();
            if (status != 200) {
                String body = Optional.ofNullable(response.getEntity())
                    .map(entity -> {
                        try {
                            return EntityUtils.toString(entity);
                        } catch (IOException ex) {
                            return "<failed to read body>";
                        }
                    })
                    .orElse("<empty>");
                throw new IllegalStateException("IDAM token request failed status=" + status + " body=" + body);
            }

            String body = EntityUtils.toString(response.getEntity());
            String token = mapper.readTree(body).path("access_token").asText("");
            if (token.isBlank()) {
                throw new IllegalStateException("IDAM token response missing access_token");
            }
            return "Bearer " + token;
        } finally {
            response.close();
        }
    }

    private String getServiceAuth() {
        return cftlib().generateDummyS2SToken("ccd_gw");
    }

    <T extends HttpRequestBase> T buildRequest(String user, String url, Function<String, T> ctor) {
        var request = ctor.apply(url);
        var token = idam.getAccessToken(user, "");
        request.addHeader("Content-Type", "application/json");
        request.addHeader("ServiceAuthorization", cftlib().generateDummyS2SToken("ccd_gw"));
        request.addHeader("Authorization",  token);
        return request;
    }

    private void withCcdAccept(HttpRequestBase request, String accept) {
        request.addHeader("experimental", "true");
        request.addHeader("Accept", accept);
    }

    @SneakyThrows
    private HttpPost prepareEventRequestWithToken(String user, String eventId, Map<String, ?> data, String token) {
        return prepareEventRequestWithToken(user, eventId, data, token, caseRef);
    }

    @SneakyThrows
    private HttpPost prepareEventRequestWithToken(
        String user,
        String eventId,
        Map<String, ?> data,
        String token,
        long reference
    ) {
        return prepareEventRequestWithToken(user, eventId, data, token, reference, null);
    }

    @SneakyThrows
    private HttpPost prepareEventRequestWithToken(
        String user,
        String eventId,
        Map<String, ?> data,
        String token,
        long reference,
        String onBehalfOfToken
    ) {
        var body = new LinkedHashMap<String, Object>();
        body.put("data", data);
        body.put("event", Map.of(
            "id", eventId,
            "summary", "summary",
            "description", "description"
        ));
        body.put("event_token", token);
        body.put("ignore_warning", false);
        if (onBehalfOfToken != null) {
            body.put("on_behalf_of_token", onBehalfOfToken);
        }

        var e = buildRequest(user, BASE_URL + "/cases/" + reference + "/events", HttpPost::new);
        withCcdAccept(e, ACCEPT_CREATE_EVENT);
        e.setEntity(new StringEntity(mapper.writeValueAsString(body), ContentType.APPLICATION_JSON));
        return e;
    }

    @SneakyThrows
    @SuppressWarnings("unchecked")
    private Map<String, Object> getLatestAuditEvent(String user, long reference, String eventId) {
        var get = buildRequest(user, BASE_URL + "/cases/" + reference + "/events", HttpGet::new);
        withCcdAccept(get, ACCEPT_CASE_EVENTS);

        try (var response = HttpClientBuilder.create().build().execute(get)) {
            Map<String, Object> result =
                mapper.readValue(EntityUtils.toString(response.getEntity()), new TypeReference<>() {});
            assertThat(response.getStatusLine().getStatusCode(), equalTo(200));
            var auditEvents = (List<Map<String, Object>>) result.get("auditEvents");
            return auditEvents.stream()
                .filter(event -> eventId.equals(event.get("id")))
                .findFirst()
                .orElseThrow();
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> significantItemFrom(Map<String, Object> event) {
        Map<String, Object> significantItem = (Map<String, Object>) event.get("significant_item");
        if (significantItem == null) {
            significantItem = (Map<String, Object>) event.get("significantItem");
        }
        assertThat("Significant item should be present in event history: " + event,
            significantItem, is(notNullValue()));
        return significantItem;
    }

    private void assertLatestEventMetadata(String eventId, String expectedSummary, String expectedDescription) {
        var latestMetadata = db.queryForMap(
            """
                SELECT ce.summary, ce.description
                  FROM ccd.case_event ce
                  JOIN ccd.case_data cd ON cd.id = ce.case_data_id
                 WHERE cd.reference = :ref
                   AND ce.event_id = :eventId
              ORDER BY ce.id DESC
                 LIMIT 1
                """,
            Map.of("ref", caseRef, "eventId", eventId)
        );

        assertThat(latestMetadata.get("summary"), equalTo(expectedSummary));
        assertThat(latestMetadata.get("description"), equalTo(expectedDescription));
    }

    private HttpPost prepareEventRequest(String user, String eventId, Map<String, ?> data) {
        return prepareEventRequestForCase(caseRef, user, eventId, data);
    }

    @SneakyThrows
    private HttpPost prepareEventRequestForCase(long reference, String user, String eventId, Map<String, ?> data) {
        var startEvent = ccdApi.startEvent(getAuthorisation(user), getServiceAuth(), String.valueOf(reference), eventId);
        Map<String, Object> submissionData = new LinkedHashMap<>(
            mapper.convertValue(startEvent.getCaseDetails().getData(), new TypeReference<Map<String, Object>>() {})
        );
        submissionData.putAll(data);
        return prepareEventRequestWithToken(user, eventId, submissionData, startEvent.getToken(), reference);
    }

    private void submitRoundTripEvent(Map<String, Object> payload) throws Exception {
        submitRoundTripEvent(caseRef, payload);
    }

    private void submitRoundTripEvent(long reference, Map<String, Object> payload) throws Exception {
        String user = "TEST_CASE_WORKER_USER@mailinator.com";
        var startEvent = ccdApi.startEvent(
            getAuthorisation(user),
            getServiceAuth(),
            String.valueOf(reference),
            CaseworkerRoundTripData.CASEWORKER_ROUNDTRIP_DATA
        );

        Map<String, Object> submissionData = new LinkedHashMap<>(payload);
        Map<String, Object> startCallbackData = mapper.convertValue(
            startEvent.getCaseDetails().getData(),
            new TypeReference<Map<String, Object>>() {}
        );
        Object startMarker = startCallbackData.get("setInAboutToStart");
        if (startMarker != null) {
            submissionData.put("setInAboutToStart", startMarker);
        }

        Map<String, Object> dataAfterMidEvent = invokeRoundTripMidEvent(reference, user, submissionData);
        Object midEventMarker = dataAfterMidEvent.get("setInMidEvent");
        if (midEventMarker != null) {
            submissionData.put("setInMidEvent", midEventMarker);
        }
        assertThat("Mid-event callback should inject marker. Response data: " + dataAfterMidEvent,
            midEventMarker, equalTo(CaseworkerRoundTripData.MID_EVENT_MARKER));

        var request = prepareEventRequestWithToken(
            user,
            CaseworkerRoundTripData.CASEWORKER_ROUNDTRIP_DATA,
            submissionData,
            startEvent.getToken(),
            reference
        );
        var response = HttpClientBuilder.create().build().execute(request);
        try {
            String responseBody = EntityUtils.toString(response.getEntity());
            assertThat("Round-trip data update should succeed. Response: " + responseBody,
                response.getStatusLine().getStatusCode(), equalTo(201));
        } finally {
            response.close();
        }
    }

    private Map<String, Object> buildRoundTripPayload() {
        String documentId = UUID.randomUUID().toString();
        String documentBaseUrl = "http://localhost/documents/" + documentId;

        Map<String, Object> document = new LinkedHashMap<>();
        document.put("document_url", documentBaseUrl);
        document.put("document_binary_url", documentBaseUrl + "/binary");
        document.put("document_filename", "round-trip.pdf");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("applicationType", "jointApplication");
        payload.put("applicant1FirstName", "RoundTripA1");
        payload.put("applicant1MiddleName", "Signal");
        payload.put("applicant1LastName", "Verifier");
        payload.put("applicant1Email", "roundtrip-a1@example.local");
        payload.put("applicant1PhoneNumber", "07000000011");
        payload.put("applicant1LanguagePreferenceWelsh", "Yes");
        payload.put("applicant1AgreedToReceiveEmails", "Yes");
        payload.put("applicant2FirstName", "RoundTripA2");
        payload.put("applicant2MiddleName", "Echo");
        payload.put("applicant2LastName", "Verifier");
        payload.put("applicant2Email", "roundtrip-a2@example.local");
        payload.put("applicant2PhoneNumber", "07000000022");
        payload.put("applicant2LanguagePreferenceWelsh", "No");
        payload.put("applicant2AgreedToReceiveEmails", "No");
        payload.put("dueDate", "2030-01-01");
        payload.put("testDocument", document);
        return payload;
    }

    private Map<String, Object> invokeRoundTripMidEvent(long reference, String user, Map<String, Object> data)
        throws Exception {
        var caseDetails = ccdApi.getCase(
            getAuthorisation(user),
            getServiceAuth(),
            String.valueOf(reference)
        );

        Map<String, Object> caseDetailsPayload = new LinkedHashMap<>();
        caseDetailsPayload.put("id", reference);
        caseDetailsPayload.put("jurisdiction", caseDetails.getJurisdiction());
        caseDetailsPayload.put("state", caseDetails.getState());
        caseDetailsPayload.put("case_type_id", NoFaultDivorce.getCaseType());
        caseDetailsPayload.put("case_data", data);

        var body = Map.of(
            "case_details", caseDetailsPayload,
            "case_details_before", caseDetailsPayload,
            "event_id", CaseworkerRoundTripData.CASEWORKER_ROUNDTRIP_DATA,
            "ignore_warning", false
        );

        String midEventUrl = "http://localhost:4013/callbacks/mid-event?page=roundTripData&eventId="
            + CaseworkerRoundTripData.CASEWORKER_ROUNDTRIP_DATA;

        var request = new HttpPost(midEventUrl);
        request.addHeader("Content-Type", "application/json");
        request.addHeader("ServiceAuthorization", getServiceAuth());
        request.addHeader("Authorization", getAuthorisation(user));
        request.setEntity(new StringEntity(mapper.writeValueAsString(body), ContentType.APPLICATION_JSON));

        var response = HttpClientBuilder.create().build().execute(request);
        try {
            assertThat("Round-trip mid-event callback should succeed",
                response.getStatusLine().getStatusCode(), equalTo(200));
            JsonNode payload = mapper.readTree(EntityUtils.toString(response.getEntity()));
            JsonNode dataNode = payload.path("data");
            assertThat("Mid-event response should include data", dataNode.isMissingNode(), is(false));
            return new LinkedHashMap<>(mapper.convertValue(
                dataNode,
                new TypeReference<Map<String, Object>>() {}
            ));
        } finally {
            EntityUtils.consumeQuietly(response.getEntity());
            response.close();
        }
    }

    private Map<String, Object> readCaseDataFromDb() {
        return readCaseDataFromDb(caseRef);
    }

    @SneakyThrows
    private Map<String, Object> readCaseDataFromDb(long reference) {
        String sql = "select data::text from ccd.case_data where reference = :ref";
        String json = db.queryForObject(sql, Map.of("ref", reference), String.class);
        return mapper.readValue(json, new TypeReference<Map<String, Object>>() {});
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> extractSubset(Map<String, Object> source, Map<String, Object> template) {
        Map<String, Object> subset = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : template.entrySet()) {
            String key = entry.getKey();
            Object expectedValue = entry.getValue();
            Object actualValue = source.get(key);

            if (expectedValue instanceof Map<?, ?> expectedNested && actualValue instanceof Map<?, ?> actualNested) {
                subset.put(key,
                    extractSubset((Map<String, Object>) actualNested, (Map<String, Object>) expectedNested));
            } else {
                subset.put(key, actualValue);
            }
        }
        return subset;
    }

    @Order(19)
    @Test
    public void testDecentralisedEventStartAndSubmitHandlers() throws Exception {
        String submittingUser = "TEST_CASE_WORKER_USER@mailinator.com";
        String submittingUserToken = getAuthorisation(submittingUser);
        var submittingUserInfo = idam.getUserInfo(submittingUserToken);

        // Verify start handler pre-populates data
        var start = ccdApi.startEvent(
            submittingUserToken,
            getServiceAuth(), String.valueOf(caseRef), DecentralisedCaseworkerAddNote.CASEWORKER_DECENTRALISED_ADD_NOTE);

        var startData = mapper.readValue(mapper.writeValueAsString(start.getCaseDetails().getData()), CaseData.class);
        assertThat(startData.getNote(), startsWith("[start] set by "));

        // Verify submit handler persists the note
        String noteText = "Decentralised test note";
        String sqlCount = "SELECT count(*) FROM case_notes";
        Integer before = db.queryForObject(sqlCount, Map.of(), Integer.class);

        var e = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            DecentralisedCaseworkerAddNote.CASEWORKER_DECENTRALISED_ADD_NOTE,
            Map.of("note", noteText),
            start.getToken());

        var response = HttpClientBuilder.create().build().execute(e);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(201));
        var responsePayload = mapper.readValue(EntityUtils.toString(response.getEntity()), Map.class);
        var afterSubmit = (Map) responsePayload.get("after_submit_callback_response");
        assertThat(afterSubmit, is(notNullValue()));
        assertThat(afterSubmit.get("confirmation_header"), equalTo("Decentralised submission complete"));
        assertThat(afterSubmit.get("confirmation_body"), equalTo("Case note saved successfully."));

        Integer after = db.queryForObject(sqlCount, Map.of(), Integer.class);
        assertThat(after, equalTo(before + 1));

        String lastNoteSql = "SELECT note FROM case_notes WHERE reference = :ref ORDER BY id DESC LIMIT 1";
        String latestNote = db.queryForObject(lastNoteSql, Map.of("ref", caseRef), String.class);
        assertThat(latestNote, equalTo(noteText));

        var submittedEvent = getLatestAuditEvent(
            submittingUser,
            caseRef,
            DecentralisedCaseworkerAddNote.CASEWORKER_DECENTRALISED_ADD_NOTE);

        assertThat(submittedEvent.get("user_id"), equalTo(submittingUserInfo.getUid()));
        assertThat(submittedEvent.get("user_first_name"), equalTo(submittingUserInfo.getGivenName()));
        assertThat(submittedEvent.get("user_last_name"), equalTo(submittingUserInfo.getFamilyName()));
        assertThat(submittedEvent.get("proxied_by"), nullValue());
        assertThat(submittedEvent.get("proxied_by_first_name"), nullValue());
        assertThat(submittedEvent.get("proxied_by_last_name"), nullValue());

        var databaseAudit = db.queryForMap(
            """
            select audit.operation::text as operation,
                   audit.table_schema,
                   audit.table_name,
                   audit.old_values::text as old_values,
                   audit.new_values::text as new_values
            from ccd.audit_log audit
            join ccd.case_event event on event.id = audit.case_event_id
            join ccd.case_data case_data on case_data.id = event.case_data_id
            where case_data.reference = :reference
              and event.event_id = :eventId
            order by audit.id desc
            limit 1
            """,
            Map.of(
                "reference", caseRef,
                "eventId", DecentralisedCaseworkerAddNote.CASEWORKER_DECENTRALISED_ADD_NOTE
            )
        );
        assertThat(databaseAudit.get("operation"), equalTo("INSERT"));
        assertThat(databaseAudit.get("table_schema"), equalTo("public"));
        assertThat(databaseAudit.get("table_name"), equalTo("case_notes"));
        assertThat(databaseAudit.get("old_values"), nullValue());
        JsonNode newValues = mapper.readTree((String) databaseAudit.get("new_values"));
        assertThat(newValues.path("reference").asLong(), equalTo(caseRef));
        assertThat(newValues.path("note").asText(), equalTo(noteText));
        assertThat(newValues.path("author").asText(), equalTo(submittingUserInfo.getName()));
    }

    @SneakyThrows
    @Order(19)
    @Test
    void systemEventCreatesHistoryAuditAndProjectedSnapshotOnce() {
        String eventId = "systemNoteAdded";
        String summary = "System note added";
        String note = "System event note";
        long reference = createAdditionalCase("TEST_SOLICITOR@mailinator.com");
        UUID idempotencyKey = UUID.randomUUID();
        Map<String, Object> params = Map.of("reference", reference);
        LocalDate resolvedTtl = LocalDate.now().plusDays(30);

        db.update(
            "update ccd.case_data set resolved_ttl = :resolvedTtl where reference = :reference",
            Map.of("reference", reference, "resolvedTtl", resolvedTtl)
        );

        Long revisionBefore = db.queryForObject(
            "select case_revision from ccd.case_data where reference = :reference",
            params,
            Long.class
        );
        Integer outboxBefore = db.queryForObject(
            "select count(*) from ccd.message_queue_candidates where reference = :reference",
            params,
            Integer.class
        );
        String stateBefore = db.queryForObject(
            "select state from ccd.case_data where reference = :reference",
            params,
            String.class
        );

        SystemEventExecutionResult executed = systemEventExecutor.execute(reference, idempotencyKey, context -> {
            assertThat(context.caseReference(), equalTo(reference));
            assertThat(context.idempotencyKey(), equalTo(idempotencyKey));
            assertThat(context.caseTypeId(), equalTo("E2E"));
            assertThat(context.currentState(), equalTo(stateBefore));
            db.update(
                "insert into case_notes(reference, author, note) "
                    + "values (:reference, 'E2E System', :note)",
                Map.of("reference", reference, "note", note)
            );
            return SystemEventResult.withStateTransition(eventId, summary, summary, State.Holding);
        });

        SystemEventExecutionResult replayed = systemEventExecutor.execute(reference, idempotencyKey, context -> {
            throw new AssertionError("An idempotent replay must not invoke the action");
        });

        assertThat(executed.outcome(), equalTo(SystemEventExecutionResult.Outcome.EXECUTED));
        assertThat(replayed.outcome(), equalTo(SystemEventExecutionResult.Outcome.REPLAYED));
        assertThat(replayed.eventId(), equalTo(executed.eventId()));

        Map<String, Object> history = db.queryForMap(
            """
            select ce.id,
                   ce.event_name,
                   ce.summary,
                   ce.user_id,
                   ce.user_first_name,
                   ce.user_last_name,
                   ce.proxied_by,
                   ce.state_id,
                   ce.state_name,
                   ce.data::text as data
              from ccd.case_event ce
              join ccd.case_data cd on cd.id = ce.case_data_id
             where cd.reference = :reference
               and ce.event_id = :eventId
            """,
            Map.of("reference", reference, "eventId", eventId)
        );
        assertThat(executed.eventId(), equalTo(((Number) history.get("id")).longValue()));
        assertThat(history.get("event_name"), equalTo(summary));
        assertThat(history.get("summary"), equalTo(summary));
        assertThat(history.get("user_id"), equalTo("00000000-0000-0000-0000-000000000042"));
        assertThat(history.get("user_first_name"), equalTo("E2E"));
        assertThat(history.get("user_last_name"), equalTo("System"));
        assertThat(history.get("proxied_by"), nullValue());
        assertThat(history.get("state_id"), equalTo(State.Holding.toString()));
        assertThat(history.get("state_name"), equalTo("20 week holding period"));

        JsonNode snapshot = mapper.readTree((String) history.get("data"));
        assertThat(StreamSupport.stream(snapshot.path("notes").spliterator(), false)
            .anyMatch(value -> note.equals(value.path("value").path("note").asText())), is(true));

        Integer matchingNotes = db.queryForObject(
            "select count(*) from case_notes where reference = :reference and note = :note",
            Map.of("reference", reference, "note", note),
            Integer.class
        );
        assertThat(matchingNotes, equalTo(1));
        assertThat(db.queryForObject(
            "select count(*) from ccd.audit_log where case_event_id = :eventId",
            Map.of("eventId", history.get("id")),
            Integer.class
        ), equalTo(1));
        assertThat(db.queryForObject(
            "select case_revision from ccd.case_data where reference = :reference",
            params,
            Long.class
        ), equalTo(revisionBefore + 1));
        assertThat(db.queryForObject(
            "select state from ccd.case_data where reference = :reference",
            params,
            String.class
        ), equalTo(State.Holding.toString()));
        assertThat(db.queryForObject(
            "select resolved_ttl from ccd.case_data where reference = :reference",
            params,
            LocalDate.class
        ), equalTo(resolvedTtl));
        assertThat(db.queryForObject(
            "select count(*) from ccd.message_queue_candidates where reference = :reference",
            params,
            Integer.class
        ), equalTo(outboxBefore));

        Long caseDataId = db.queryForObject(
            "select id from ccd.case_data where reference = :reference",
            params,
            Long.class
        );
        await()
            .pollInterval(Duration.ofSeconds(1))
            .atMost(ELASTICSEARCH_ASSERTION_TIMEOUT)
            .untilAsserted(() -> {
                JsonNode indexed = fetchElasticsearchDocument(caseDataId);
                assertThat(indexed.path("case_revision").asLong(), equalTo(revisionBefore + 1));
                assertThat(indexed.path("state").asText(), equalTo(State.Holding.toString()));
                assertThat(StreamSupport.stream(indexed.path("data").path("notes").spliterator(), false)
                    .anyMatch(value -> note.equals(value.path("value").path("note").asText())), is(true));
            });
    }

    @SneakyThrows
    @Order(19)
    @Test
    void systemEventPublishesPostActionJpaProjection() {
        String note = "Published system event note";
        long reference = createAdditionalCase("TEST_SOLICITOR@mailinator.com");

        systemEventExecutor.execute(reference, UUID.randomUUID(), context -> {
            jpaCaseNoteRepository.save(new JpaCaseNote(reference, "E2E System", note));
            return SystemEventResult.withoutStateTransition(
                PublishedEvent.class.getSimpleName(),
                "Published Event"
            );
        });

        String messageInformation = db.queryForObject(
            """
            select message_information::text
              from ccd.message_queue_candidates
             where reference = :reference
            """,
            Map.of("reference", reference),
            String.class
        );
        JsonNode publishedData = mapper.readTree(messageInformation)
            .path("AdditionalData")
            .path("Data");

        assertThat(StreamSupport.stream(publishedData.path("notes").spliterator(), false)
            .anyMatch(value -> note.equals(value.path("value").path("note").asText())), is(true));
    }

    @SneakyThrows
    @Order(19)
    @Test
    void systemEventCanActOnBehalfOfAUserWithoutPublishingUnconfiguredEvent() {
        String user = "TEST_CASE_WORKER_USER@mailinator.com";
        String eventId = "unconfiguredSystemEvent";
        var userInfo = idam.getUserInfo(getAuthorisation(user));
        long reference = createAdditionalCase("TEST_SOLICITOR@mailinator.com");
        Map<String, Object> params = Map.of("reference", reference);
        Integer outboxBefore = db.queryForObject(
            "select count(*) from ccd.message_queue_candidates where reference = :reference",
            params,
            Integer.class
        );

        systemEventExecutor.execute(
            reference,
            new ActorAttribution(userInfo.getUid(), userInfo.getGivenName(), userInfo.getFamilyName()),
            UUID.randomUUID(),
            context -> {
                db.update(
                    "insert into case_notes(reference, author, note) "
                        + "values (:reference, :author, 'On behalf of user')",
                    Map.of("reference", reference, "author", userInfo.getName())
                );
                return SystemEventResult.withoutStateTransition(
                    eventId,
                    "Unconfigured system event"
                );
            }
        );

        Map<String, Object> history = db.queryForMap(
            """
            select ce.event_name,
                   ce.summary,
                   ce.user_id,
                   ce.user_first_name,
                   ce.user_last_name,
                   ce.proxied_by,
                   ce.proxied_by_first_name,
                   ce.proxied_by_last_name
              from ccd.case_event ce
              join ccd.case_data cd on cd.id = ce.case_data_id
             where cd.reference = :reference
               and ce.event_id = :eventId
            """,
            Map.of("reference", reference, "eventId", eventId)
        );
        assertThat(history.get("event_name"), equalTo("Unconfigured system event"));
        assertThat(history.get("summary"), nullValue());
        assertThat(history.get("user_id"), equalTo(userInfo.getUid()));
        assertThat(history.get("user_first_name"), equalTo(userInfo.getGivenName()));
        assertThat(history.get("user_last_name"), equalTo(userInfo.getFamilyName()));
        assertThat(history.get("proxied_by"), equalTo("00000000-0000-0000-0000-000000000042"));
        assertThat(history.get("proxied_by_first_name"), equalTo("E2E"));
        assertThat(history.get("proxied_by_last_name"), equalTo("System"));
        assertThat(db.queryForObject(
            "select count(*) from ccd.message_queue_candidates where reference = :reference",
            params,
            Integer.class
        ), equalTo(outboxBefore));
    }

    @SneakyThrows
    @Order(19)
    @Test
    void failedSystemEventsRollBackAllLocalChanges() {
        long reference = createAdditionalCase("TEST_SOLICITOR@mailinator.com");
        Map<String, Object> params = Map.of("reference", reference);
        Long revisionBefore = db.queryForObject(
            "select case_revision from ccd.case_data where reference = :reference",
            params,
            Long.class
        );

        assertThrows(IllegalStateException.class, () -> systemEventExecutor.execute(
            reference,
            UUID.randomUUID(),
            context -> {
                db.update(
                    "insert into case_notes(reference, author, note) "
                        + "values (:reference, 'E2E System', 'Rolled back exception')",
                    params
                );
                throw new IllegalStateException("Expected action failure");
            }
        ));

        UndeclaredThrowableException checkedFailure = assertThrows(
            UndeclaredThrowableException.class,
            () -> systemEventExecutor.execute(
                reference,
                UUID.randomUUID(),
                context -> {
                    db.update(
                        "insert into case_notes(reference, author, note) "
                            + "values (:reference, 'E2E System', 'Rolled back checked exception')",
                        params
                    );
                    return throwCheckedSystemEventException();
                }
            )
        );
        assertThat(checkedFailure.getUndeclaredThrowable(), instanceOf(IOException.class));

        assertSystemEventResultRejected(
            reference,
            SystemEventResult.withoutStateTransition("e".repeat(71), "Valid event"),
            "System event ID exceeds 70 characters"
        );
        assertSystemEventResultRejected(
            reference,
            SystemEventResult.withoutStateTransition("validEvent", "e".repeat(31)),
            "System event name exceeds 30 characters"
        );
        assertSystemEventResultRejected(
            reference,
            SystemEventResult.withoutStateTransition("validEvent", "Valid event", "s".repeat(1025)),
            "System event summary exceeds 1024 characters"
        );
        assertSystemEventResultRejected(
            reference,
            SystemEventResult.withStateTransition("validEvent", "Valid event", OversizedState.VALUE),
            "System event state exceeds 255 characters"
        );

        assertThat(db.queryForObject(
            "select count(*) from case_notes where reference = :reference",
            params,
            Integer.class
        ), equalTo(0));
        assertThat(db.queryForObject(
            "select count(*) from ccd.audit_log audit "
                + "join ccd.case_event event on event.id = audit.case_event_id "
                + "join ccd.case_data case_data on case_data.id = event.case_data_id "
                + "where case_data.reference = :reference",
            params,
            Integer.class
        ), equalTo(0));
        assertThat(db.queryForObject(
            "select case_revision from ccd.case_data where reference = :reference",
            params,
            Long.class
        ), equalTo(revisionBefore));

        assertThrows(IllegalTransactionStateException.class, () -> transactionTemplate.executeWithoutResult(status ->
            systemEventExecutor.execute(
                reference,
                UUID.randomUUID(),
                context -> SystemEventResult.withoutStateTransition(
                    "nestedEvent",
                    "Nested event",
                    "Nested event"
                )
            )
        ));

        assertThrows(IllegalArgumentException.class, () -> systemEventExecutor.execute(
            reference,
            (ActorAttribution) null,
            UUID.randomUUID(),
            context -> SystemEventResult.withoutStateTransition(
                "missingActor",
                "Missing actor",
                "Missing actor"
            )
        ));

        AtomicBoolean missingCaseActionInvoked = new AtomicBoolean();
        ResponseStatusException missingCase = assertThrows(
            ResponseStatusException.class,
            () -> systemEventExecutor.execute(
                9999999999999999L,
                UUID.randomUUID(),
                context -> {
                    missingCaseActionInvoked.set(true);
                    return SystemEventResult.withoutStateTransition(
                        "missingCase",
                        "Missing case",
                        "Missing case"
                    );
                }
            )
        );
        assertThat(missingCase.getStatusCode().value(), equalTo(404));
        assertThat(missingCaseActionInvoked.get(), is(false));
    }

    @SneakyThrows
    private SystemEventResult throwCheckedSystemEventException() {
        throw new IOException("Expected checked action failure");
    }

    private void assertSystemEventResultRejected(
        long reference,
        SystemEventResult result,
        String expectedMessage
    ) {
        IllegalArgumentException failure = assertThrows(
            IllegalArgumentException.class,
            () -> systemEventExecutor.execute(reference, UUID.randomUUID(), context -> result)
        );
        assertThat(failure.getMessage(), equalTo(expectedMessage));
    }

    @Order(19)
    @Test
    public void decentralisedEventHistoryPreservesOnBehalfUserAndProxy() throws Exception {
        String submittingUser = "TEST_CASE_WORKER_USER@mailinator.com";
        String onBehalfOfUser = "TEST_SOLICITOR@mailinator.com";
        String submittingUserToken = getAuthorisation(submittingUser);
        String onBehalfOfUserToken = getAuthorisation(onBehalfOfUser);
        var submittingUserInfo = idam.getUserInfo(submittingUserToken);
        var onBehalfOfUserInfo = idam.getUserInfo(onBehalfOfUserToken);
        long proxiedCaseRef = createAdditionalCase(onBehalfOfUser);

        var start = ccdApi.startEvent(
            submittingUserToken,
            getServiceAuth(),
            String.valueOf(proxiedCaseRef),
            DecentralisedCaseworkerAddNote.CASEWORKER_DECENTRALISED_ADD_NOTE);

        var request = prepareEventRequestWithToken(
            submittingUser,
            DecentralisedCaseworkerAddNote.CASEWORKER_DECENTRALISED_ADD_NOTE,
            Map.of("note", "Decentralised proxied history test"),
            start.getToken(),
            proxiedCaseRef,
            onBehalfOfUserToken);

        var response = HttpClientBuilder.create().build().execute(request);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(201));

        var submittedEvent = getLatestAuditEvent(
            submittingUser,
            proxiedCaseRef,
            DecentralisedCaseworkerAddNote.CASEWORKER_DECENTRALISED_ADD_NOTE);

        assertThat(submittedEvent.get("user_id"), equalTo(onBehalfOfUserInfo.getUid()));
        assertThat(submittedEvent.get("user_first_name"), equalTo(onBehalfOfUserInfo.getGivenName()));
        assertThat(submittedEvent.get("user_last_name"), equalTo(onBehalfOfUserInfo.getFamilyName()));
        assertThat(submittedEvent.get("proxied_by"), equalTo(submittingUserInfo.getUid()));
        assertThat(submittedEvent.get("proxied_by_first_name"), equalTo(submittingUserInfo.getGivenName()));
        assertThat(submittedEvent.get("proxied_by_last_name"), equalTo(submittingUserInfo.getFamilyName()));
    }

    @Order(19)
    @Test
    public void decentralisedSubmitHandlerCanOverrideEventMetadata() throws Exception {
        var stateBefore = ccdApi.getCase(getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(), String.valueOf(caseRef)).getState();
        var start = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            String.valueOf(caseRef),
            DecentralisedOverrideEventMetadata.EVENT_ID
        );

        var request = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            DecentralisedOverrideEventMetadata.EVENT_ID,
            Map.of("note", "metadata override"),
            start.getToken(),
            caseRef
        );
        // The start and submit handlers are each given the state the case is in before the event.
        assertThat(start.getCaseDetails().getData().get("note"),
            equalTo(DecentralisedOverrideEventMetadata.PRIOR_STATE_PREFIX + stateBefore));

        var response = HttpClientBuilder.create().build().execute(request);
        try {
            assertThat(response.getStatusLine().getStatusCode(), equalTo(201));
        } finally {
            response.close();
        }

        assertLatestEventMetadata(
            DecentralisedOverrideEventMetadata.EVENT_ID,
            DecentralisedOverrideEventMetadata.METADATA_OVERRIDE_PREFIX + " summary",
            DecentralisedOverrideEventMetadata.PRIOR_STATE_PREFIX + stateBefore
        );
    }

    @Order(19)
    @Test
    public void aboutToSubmitCallbackCanOverrideEventMetadata() throws Exception {
        var dataBefore = storedCaseData(caseRef);
        var start = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            String.valueOf(caseRef),
            CaseworkerOverrideEventMetadata.EVENT_ID
        );

        var request = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            CaseworkerOverrideEventMetadata.EVENT_ID,
            Map.of("note", "metadata override"),
            start.getToken(),
            caseRef
        );

        var response = HttpClientBuilder.create().build().execute(request);
        try {
            assertThat(response.getStatusLine().getStatusCode(), equalTo(201));
        } finally {
            response.close();
        }

        assertLatestEventMetadata(
            CaseworkerOverrideEventMetadata.EVENT_ID,
            CaseworkerOverrideEventMetadata.METADATA_OVERRIDE_PREFIX + " summary",
            CaseworkerOverrideEventMetadata.METADATA_OVERRIDE_PREFIX + " description"
        );
        // The callback returns metadata and no data, so the stored case data is kept.
        var dataAfter = storedCaseData(caseRef);
        assertThat(dataBefore.path("applicationType").isTextual(), is(true));
        assertThat(dataAfter.path("applicationType"), equalTo(dataBefore.path("applicationType")));
        assertThat(dataAfter.path("applicant1FirstName"), equalTo(dataBefore.path("applicant1FirstName")));
    }

    @Order(20)
    @Test
    public void testDecentralisedSubmitHandlerErrorsAreRolledBack() throws Exception {
        String sqlCountByCase = "SELECT count(*) FROM case_notes WHERE reference = :ref";
        Integer before = db.queryForObject(sqlCountByCase, Map.of("ref", caseRef), Integer.class);
        Integer auditsBefore = auditCountForCase(caseRef);

        var start = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            String.valueOf(caseRef),
            DecentralisedCaseworkerAddNoteFailure.CASEWORKER_DECENTRALISED_ADD_NOTE_FAIL
        );

        String noteText = "Decentralised failing note";
        var request = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            DecentralisedCaseworkerAddNoteFailure.CASEWORKER_DECENTRALISED_ADD_NOTE_FAIL,
            Map.of("note", noteText),
            start.getToken()
        );

        var response = HttpClientBuilder.create().build().execute(request);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(422));

        var payload = mapper.readValue(EntityUtils.toString(response.getEntity()), Map.class);
        @SuppressWarnings("unchecked")
        List<String> callbackErrors = (List<String>) payload.get("callbackErrors");
        assertThat("callback errors should include simulated failure",
            callbackErrors, contains("Simulated decentralised failure"));

        Integer after = db.queryForObject(sqlCountByCase, Map.of("ref", caseRef), Integer.class);
        assertThat(after, equalTo(before));
        assertThat(auditCountForCase(caseRef), equalTo(auditsBefore));
    }

    @Order(20)
    @Test
    public void legacyErrorMessageOverrideRollsBackSubmission() throws Exception {
        Map<String, Object> params = Map.of("reference", caseRef);
        String caseBefore = db.queryForObject(
            "select data::text || case_revision from ccd.case_data where reference = :reference", params, String.class);
        Integer notesBefore = db.queryForObject(
            "select count(*) from case_notes where reference = :reference", params, Integer.class);
        Integer outboxBefore = db.queryForObject(
            "select count(*) from ccd.message_queue_candidates where reference = :reference", params, Integer.class);
        Integer auditsBefore = auditCountForCase(caseRef);

        var start = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            String.valueOf(caseRef),
            PublishedEvent.class.getSimpleName()
        );
        var request = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            PublishedEvent.class.getSimpleName(),
            Map.of("note", PublishedEvent.ERROR_MESSAGE_OVERRIDE_NOTE),
            start.getToken()
        );

        var response = HttpClientBuilder.create().build().execute(request);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(422));

        var payload = mapper.readValue(EntityUtils.toString(response.getEntity()), Map.class);
        @SuppressWarnings("unchecked")
        List<String> callbackErrors = (List<String>) payload.get("callbackErrors");
        assertThat(callbackErrors, contains(PublishedEvent.ERROR_MESSAGE_OVERRIDE));

        assertThat(db.queryForObject(
            "select data::text || case_revision from ccd.case_data where reference = :reference", params, String.class),
            equalTo(caseBefore));
        assertThat(db.queryForObject(
            "select count(*) from case_notes where reference = :reference", params, Integer.class),
            equalTo(notesBefore));
        assertThat(db.queryForObject(
            "select count(*) from ccd.message_queue_candidates where reference = :reference", params, Integer.class),
            equalTo(outboxBefore));
        assertThat(auditCountForCase(caseRef), equalTo(auditsBefore));
    }

    @Order(21)
    @Test
    public void shouldPersistCaseLinksAndUpdateDerivedTable() throws Exception {
        long firstLinkedCase = createAdditionalCase("TEST_SOLICITOR2@mailinator.com");
        long secondLinkedCase = createAdditionalCase("solicitora@gmail.com");

        submitCaseLinksUpdate(buildCaseLinksPayload(firstLinkedCase, secondLinkedCase), "Initial linked cases");

        var initialPersistedLinks = fetchCaseLinks(caseRef);
        assertThat(initialPersistedLinks, hasSize(2));
        assertThat(initialPersistedLinks.stream().map(CaseLinkRow::linkedReference).toList(),
            containsInAnyOrder(firstLinkedCase, secondLinkedCase));
        assertThat(initialPersistedLinks.stream().map(CaseLinkRow::standardLink).toList(), everyItem(is(true)));

        var caseDetails = ccdApi.getCase(getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(), String.valueOf(caseRef));
        var caseData = mapper.readValue(mapper.writeValueAsString(caseDetails.getData()), CaseData.class);
        List<ListValue<CaseLink>> caseLinks = caseData.getCaseLinks();
        assertThat(caseLinks, is(notNullValue()));
        assertThat(caseLinks.size(), equalTo(2));
        assertThat(caseLinks.stream()
            .map(listValue -> listValue.getValue().getCaseReference())
            .toList(), containsInAnyOrder(formatCaseReference(firstLinkedCase), formatCaseReference(secondLinkedCase)));

        long replacementLinkedCase = createAdditionalCase("solicitorb@gmail.com");
        submitCaseLinksUpdate(buildCaseLinksPayload(replacementLinkedCase), "Updated linked cases");

        var updatedPersistedLinks = fetchCaseLinks(caseRef);
        assertThat(updatedPersistedLinks, hasSize(1));
        assertThat(updatedPersistedLinks.get(0).linkedReference(), equalTo(replacementLinkedCase));
        assertThat(updatedPersistedLinks.get(0).standardLink(), is(true));

        var refreshedCaseDetails = ccdApi.getCase(getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(), String.valueOf(caseRef));
        var refreshedCaseData = mapper.readValue(mapper.writeValueAsString(refreshedCaseDetails.getData()), CaseData.class);
        List<ListValue<CaseLink>> refreshedCaseLinks = refreshedCaseData.getCaseLinks();
        assertThat(refreshedCaseLinks, is(notNullValue()));
        assertThat(refreshedCaseLinks.size(), equalTo(1));
        assertThat(refreshedCaseLinks.get(0).getValue().getCaseReference(),
            equalTo(formatCaseReference(replacementLinkedCase)));
    }

    @Order(22)
    @Test
    public void decentralisedEventsDoNotIncrementCaseDataVersion() throws Exception {
        var params = Map.of("ref", caseRef);
        Integer versionBefore = db.queryForObject(
            "SELECT version FROM ccd.case_data WHERE reference = :ref",
            params,
            Integer.class
        );

        assertThat("expected existing case version", versionBefore, is(notNullValue()));

        var start = ccdApi.startEvent(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            String.valueOf(caseRef),
            DecentralisedCaseworkerAddNote.CASEWORKER_DECENTRALISED_ADD_NOTE
        );

        var request = prepareEventRequestWithToken(
            "TEST_CASE_WORKER_USER@mailinator.com",
            DecentralisedCaseworkerAddNote.CASEWORKER_DECENTRALISED_ADD_NOTE,
            Map.of("note", "Version guard"),
            start.getToken()
        );

        var response = HttpClientBuilder.create().build().execute(request);
        try {
            assertThat(response.getStatusLine().getStatusCode(), equalTo(201));
            EntityUtils.consumeQuietly(response.getEntity());
        } finally {
            response.close();
        }

        Integer versionAfter = db.queryForObject(
            "SELECT version FROM ccd.case_data WHERE reference = :ref",
            params,
            Integer.class
        );

        assertThat("decentralised event should not bump case_data.version when no blob update supplied",
            versionAfter, equalTo(versionBefore));

    }

    @SneakyThrows
    @Order(23)
    @Test
    void decentralisedReindexingUsesQueueWithoutRevisionBump() {
        Long caseDataId = db.queryForObject(
            "SELECT id FROM ccd.case_data WHERE reference = :ref",
            Map.of("ref", caseRef),
            Long.class
        );
        assertThat("Case data id should not be null", caseDataId, is(notNullValue()));

        Integer revisionBefore = db.queryForObject(
            "SELECT case_revision FROM ccd.case_data WHERE reference = :ref",
            Map.of("ref", caseRef),
            Integer.class
        );
        assertThat("Existing revision should be available", revisionBefore, is(notNullValue()));

        await()
            .pollInterval(Duration.ofSeconds(1))
            .atMost(ELASTICSEARCH_ASSERTION_TIMEOUT)
            .untilAsserted(() -> assertThat(
                "Elasticsearch revision should match datastore before reindexing",
                fetchElasticsearchDocument(caseDataId).path("case_revision").asInt(),
                equalTo(revisionBefore)
            ));

        JsonNode originalDoc = fetchElasticsearchDocument(caseDataId);

        JsonNode corruptedDoc = originalDoc.deepCopy();
        ((ObjectNode) corruptedDoc).put("state", "MutatedState");
        pushElasticsearchDocument(caseDataId, revisionBefore, corruptedDoc);

        await()
            .pollInterval(Duration.ofSeconds(1))
            .atMost(Duration.ofSeconds(10))
            .untilAsserted(() -> assertThat(
                "Elasticsearch document should reflect the mutation",
                fetchElasticsearchDocument(caseDataId).path("state").asText(),
                equalTo("MutatedState")
            ));

        int enqueued = reindexQueueService.enqueueCasesModifiedSince(LocalDate.now().minusYears(1));
        assertThat("Expected to enqueue at least one case for reindexing", enqueued, greaterThan(0));

        await()
            .pollInterval(Duration.ofSeconds(1))
            .atMost(Duration.ofSeconds(30))
            .untilAsserted(() -> {
                JsonNode refreshedDoc = fetchElasticsearchDocument(caseDataId);
                assertThat("Elasticsearch revision should remain unchanged", refreshedDoc.path("case_revision").asInt(),
                    equalTo(revisionBefore));
                assertThat("Elasticsearch state should drop the corruption", refreshedDoc.path("state").asText(),
                    not(equalTo("MutatedState")));
            });
    }

    @SneakyThrows
    @Order(24)
    @Test
    void roundTripDataSurvivesCaseLifecycle() {
        Map<String, Object> payload = buildRoundTripPayload();
        submitRoundTripEvent(payload);

        Map<String, Object> callbackInjectedFields = Map.of(
            "setInAboutToStart", CaseworkerRoundTripData.START_CALLBACK_MARKER,
            "setInMidEvent", CaseworkerRoundTripData.MID_EVENT_MARKER,
            "setInAboutToSubmit", CaseworkerRoundTripData.SUBMIT_CALLBACK_MARKER
        );

        Map<String, Object> expectedPersistedData = new LinkedHashMap<>(payload);
        expectedPersistedData.putAll(callbackInjectedFields);

        Map<String, Object> latestCaseData = mapper.convertValue(
            ccdApi.getCase(
                getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
                getServiceAuth(),
                String.valueOf(caseRef)
            ).getData(),
            new TypeReference<Map<String, Object>>() {}
        );

        Map<String, Object> datastoreSnapshot = readCaseDataFromDb();

        assertThat("CCD case view should retain the round-trip payload plus callback fields",
            extractSubset(latestCaseData, expectedPersistedData), equalTo(expectedPersistedData));
        assertThat("Datastore JSON should retain the round-trip payload plus callback fields",
            extractSubset(datastoreSnapshot, expectedPersistedData), equalTo(expectedPersistedData));
    }

    @SneakyThrows
    @Order(24)
    @Test
    void sdkComplexTypesSurviveCaseLifecycle() {
        // The fix for nested values behind a prefixed @JsonUnwrapped is auto-configured by the SDK.
        // It must reach the running service's mapper, not only the test contexts that import it.
        assertThat("SDK Jackson auto-configuration must reach the running service",
            mapper.getRegisteredModuleIds(), hasItem(UnwrappedPrefixModule.class.getName()));

        // A case of its own, so any damage done to it cannot affect the tests sharing caseRef.
        long reference = createAdditionalCase("TEST_SOLICITOR@mailinator.com");
        String user = "TEST_CASE_WORKER_USER@mailinator.com";
        Map<String, Object> payload = RoundTripFixture.loadAsMap(
            mapper, RoundTripFixture.SDK_COMPLEX_TYPES, reference);
        submitRoundTripEvent(reference, payload);

        JsonNode expected = mapper.valueToTree(payload);
        JsonNode caseView = mapper.valueToTree(ccdApi.getCase(
            getAuthorisation(user),
            getServiceAuth(),
            String.valueOf(reference)
        ).getData());
        JsonNode datastore = mapper.valueToTree(readCaseDataFromDb(reference));

        List<String> differences = new ArrayList<>();
        RoundTripFixture.lostOrChanged(expected, datastore).forEach(d -> differences.add("datastore " + d));
        RoundTripFixture.lostOrChanged(expected, caseView).forEach(d -> differences.add("case view " + d));
        try {
            ccdApi.startEvent(getAuthorisation(user), getServiceAuth(), String.valueOf(reference),
                CaseworkerRoundTripData.CASEWORKER_ROUNDTRIP_DATA);
        } catch (Exception e) {
            differences.add("BROKEN  case can no longer start events: " + e.getMessage());
        }
        assertThat(RoundTripFixture.describe(differences), differences, empty());
    }

    @SneakyThrows
    @Order(24)
    @Test
    void richTextAreaSurvivesCallbacksPersistenceAndUpdates() {
        long reference = createAdditionalCase("TEST_SOLICITOR@mailinator.com");
        String user = "TEST_CASE_WORKER_USER@mailinator.com";

        for (String html : List.of(
            "<p>Case notes with <strong>bold</strong> and <em>italic</em> text.</p>",
            "<h2>Updated notes</h2><ul><li>First item</li><li>Second item</li></ul>"
        )) {
            Map<String, Object> payload = Map.of("richTextNotes", html);
            Map<String, Object> callbackData = invokeRoundTripMidEvent(reference, user, payload);
            assertThat("Mid-event callback should preserve rich text HTML",
                callbackData.get("richTextNotes"), equalTo(html));

            submitRoundTripEvent(reference, payload);

            var caseDetails = ccdApi.getCase(getAuthorisation(user), getServiceAuth(), String.valueOf(reference));
            var caseData = mapper.convertValue(caseDetails.getData(), CaseData.class);
            assertThat("CCD case view should retain rich text HTML", caseData.getRichTextNotes(), equalTo(html));
            assertThat("Datastore should retain rich text HTML",
                readCaseDataFromDb(reference).get("richTextNotes"), equalTo(html));

            var nextEvent = ccdApi.startEvent(getAuthorisation(user), getServiceAuth(), String.valueOf(reference),
                CaseworkerRoundTripData.CASEWORKER_ROUNDTRIP_DATA);
            assertThat("About-to-start callback should preserve stored rich text HTML",
                nextEvent.getCaseDetails().getData().get("richTextNotes"), equalTo(html));
        }
    }

    @SneakyThrows
    @Order(25)
    @Test
    void simpleCaseCreationEventAddsMarkers() {
        var creation = createSimpleCase("TEST_CASE_WORKER_USER@mailinator.com", Map.of(
            "subject", "Simple case subject",
            "description", "Initial simple case description"
        ));

        var startData = mapper.convertValue(creation.start().getCaseDetails().getData(), SimpleCaseData.class);
        assertThat(startData.getCreationMarker(), equalTo(SimpleCaseConfiguration.START_CALLBACK_MARKER));

        assertThat(creation.status(), equalTo(201));
        Map<String, Object> result = mapper.readValue(creation.body(), new TypeReference<>() {});
        simpleCaseRef = Long.parseLong((String) result.get("id"));
        assertThat(result.get("state"), equalTo(SimpleCaseState.CREATED.name()));

        var storedCase = ccdApi.getCase(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            String.valueOf(simpleCaseRef)
        );
        var storedData = mapper.convertValue(storedCase.getData(), SimpleCaseData.class);
        System.out.println("Simple case data after creation: " + storedCase.getData());
        assertThat(storedData.getCreationMarker(), equalTo(SimpleCaseConfiguration.SUBMIT_CALLBACK_MARKER));
        assertThat(storedData.getDescription(), equalTo("Initial simple case description"));
        // The hook saw the state the handler's response set and its outcome is what CCD stored.
        assertThat(storedData.getPostEventHookOutcome(), equalTo(SimpleCaseConfiguration.postEventHookOutcome(
            SimpleCaseConfiguration.CREATE_EVENT, SimpleCaseState.CREATED)));
    }

    @SneakyThrows
    @Order(26)
    @Test
    void simpleCaseCreationRejectedByThePostEventHookCreatesNoCase() {
        String countSql = "select count(*) from ccd.case_data where case_type_id = :caseType";
        Map<String, Object> params = Map.of("caseType", SimpleCaseConfiguration.CASE_TYPE);
        Integer casesBefore = db.queryForObject(countSql, params, Integer.class);

        var creation = createSimpleCase("TEST_CASE_WORKER_USER@mailinator.com",
            Map.of("subject", SimpleCaseConfiguration.POST_EVENT_HOOK_REJECTED_SUBJECT));

        // The hook's exception fails the service's submit with a 500, which CCD reports as a 502.
        assertThat("create returned " + creation.body(), creation.status(), equalTo(502));
        assertThat(mapper.readTree(creation.body()).path("message").asText(),
            containsString("[500] during [POST] to [http://localhost:4013/ccd-persistence/cases]"));

        assertThat(db.queryForObject(countSql, params, Integer.class), equalTo(casesBefore));
        assertThat(db.queryForObject(
            "select count(*) from ccd.case_data where data ->> 'subject' = :subject",
            Map.of("subject", SimpleCaseConfiguration.POST_EVENT_HOOK_REJECTED_SUBJECT),
            Integer.class
        ), equalTo(0));
    }

    @SneakyThrows
    @Order(26)
    @Test
    void simpleCaseCreationRefusedByThePostEventHookLeavesNothingBehind() {
        String countSql = "select count(*) from ccd.case_data where case_type_id = :caseType";
        Map<String, Object> params = Map.of("caseType", SimpleCaseConfiguration.CASE_TYPE);
        Integer casesBefore = db.queryForObject(countSql, params, Integer.class);
        var pointersBefore = dataStoreCasePointers(SimpleCaseConfiguration.CASE_TYPE);

        var creation = createSimpleCase("TEST_CASE_WORKER_USER@mailinator.com",
            Map.of("subject", SimpleCaseConfiguration.POST_EVENT_HOOK_REFUSED_SUBJECT));

        assertThat("create returned " + creation.body(), creation.status(), equalTo(422));
        assertThat(creation.body(), containsString(SimpleCaseConfiguration.POST_EVENT_HOOK_REFUSAL));

        // Unlike a hook that throws, one that refuses with errors lets CCD roll back the case pointer.
        assertThat(dataStoreCasePointers(SimpleCaseConfiguration.CASE_TYPE).keySet(),
            equalTo(pointersBefore.keySet()));
        assertThat(db.queryForObject(countSql, params, Integer.class), equalTo(casesBefore));
    }

    private record SimpleCaseCreation(StartEventResponse start, int status, String body) { }

    /**
     * Starts the simple case type's creation event as the user and submits the case data CCD started it
     * with, overlaid with the given fields.
     */
    @SneakyThrows
    private SimpleCaseCreation createSimpleCase(String user, Map<String, Object> fields) {
        var start = ccdApi.startCase(getAuthorisation(user), getServiceAuth(),
            SimpleCaseConfiguration.CASE_TYPE, SimpleCaseConfiguration.CREATE_EVENT);
        Map<String, Object> submissionData = new LinkedHashMap<>(
            mapper.convertValue(start.getCaseDetails().getData(), new TypeReference<Map<String, Object>>() {})
        );
        submissionData.putAll(fields);

        var createCase = buildRequest(user,
            BASE_URL + "/data/case-types/" + SimpleCaseConfiguration.CASE_TYPE + "/cases?ignore-warning=false",
            HttpPost::new);
        withCcdAccept(createCase, ACCEPT_CREATE_CASE);
        createCase.setEntity(new StringEntity(mapper.writeValueAsString(Map.of(
            "data", submissionData,
            "event", Map.of("id", SimpleCaseConfiguration.CREATE_EVENT, "summary", "", "description", ""),
            "event_token", start.getToken(),
            "ignore_warning", false
        )), ContentType.APPLICATION_JSON));

        try (var response = HttpClientBuilder.create().build().execute(createCase)) {
            return new SimpleCaseCreation(start, response.getStatusLine().getStatusCode(),
                EntityUtils.toString(response.getEntity()));
        }
    }

    @SneakyThrows
    private Map<Long, String> dataStoreCasePointers(String caseType) {
        var pointers = new LinkedHashMap<Long, String>();
        try (Connection dataStoreDb = super.cftlib().getConnection(Database.Datastore);
             PreparedStatement statement = dataStoreDb.prepareStatement(
                 "SELECT reference, state FROM case_data WHERE case_type_id = ?")) {
            statement.setString(1, caseType);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    pointers.put(rs.getLong(1), rs.getString(2));
                }
            }
        }
        return pointers;
    }

    @SneakyThrows
    @Order(26)
    @Test
    void simpleCaseBlobPersistsRawValues() {
        assertThat("Simple case must be created before persisting assertions", simpleCaseRef, greaterThan(0L));

        var persistedCase = db.queryForMap("""
            SELECT state,
                   data::text AS data
              FROM ccd.case_data
             WHERE reference = :reference
            """,
            Map.of("reference", simpleCaseRef)
        );
        assertThat("Expected a persisted record for simple case " + simpleCaseRef, persistedCase, is(notNullValue()));
        assertThat("Case state should remain CREATED before follow-up",
            (String) persistedCase.get("state"),
            equalTo(SimpleCaseState.CREATED.name()));

        var dataNode = mapper.readTree((String) persistedCase.get("data"));
        assertThat(dataNode.path("subject").asText(), equalTo("Simple case subject"));
        assertThat(dataNode.path("description").asText(), equalTo("Initial simple case description"));
        assertThat(dataNode.path("creationMarker").asText(),
            equalTo(SimpleCaseConfiguration.SUBMIT_CALLBACK_MARKER));
        assertThat(dataNode.path("postEventHookOutcome").asText(), equalTo(SimpleCaseConfiguration
            .postEventHookOutcome(SimpleCaseConfiguration.CREATE_EVENT, SimpleCaseState.CREATED)));
        assertThat("Hyphenated reference must be derived at projection time only",
            dataNode.has("hyphenatedCaseRef"), is(false));
    }

    @SneakyThrows
    @Order(27)
    @Test
    void simpleCaseFollowUpEventUpdatesNote() {
        var request = prepareEventRequestForCase(
            simpleCaseRef,
            "TEST_CASE_WORKER_USER@mailinator.com",
            SimpleCaseConfiguration.FOLLOW_UP_EVENT,
            Map.of("followUpNote", "Follow up detail")
        );

        var response = HttpClientBuilder.create().build().execute(request);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(201));

        var updatedCase = ccdApi.getCase(
            getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
            getServiceAuth(),
            String.valueOf(simpleCaseRef)
        );
        var updatedData = mapper.convertValue(updatedCase.getData(), SimpleCaseData.class);
        System.out.println("Simple case data after follow up: " + updatedCase.getData());
        assertThat(updatedCase.getState(), equalTo(SimpleCaseState.FOLLOW_UP.name()));
        assertThat(updatedData.getFollowUpMarker(), equalTo(SimpleCaseConfiguration.FOLLOW_UP_CALLBACK_MARKER));
        assertThat(updatedData.getFollowUpNote(), containsString("Follow up detail"));
        assertThat(updatedData.getPostEventHookOutcome(), equalTo(SimpleCaseConfiguration.postEventHookOutcome(
            SimpleCaseConfiguration.FOLLOW_UP_EVENT, SimpleCaseState.FOLLOW_UP)));
    }

    @SneakyThrows
    @Order(28)
    @Test
    void simpleCaseCallbackReturningOnlyAStateKeepsCaseData() {
        var request = prepareEventRequestForCase(
            simpleCaseRef,
            "TEST_CASE_WORKER_USER@mailinator.com",
            SimpleCaseConfiguration.STATE_ONLY_EVENT,
            Map.of()
        );

        var response = HttpClientBuilder.create().build().execute(request);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(201));

        var storedData = storedCaseData(simpleCaseRef);
        assertThat(storedData.path("subject").asText(), equalTo("Simple case subject"));
        assertThat(storedData.path("description").asText(), equalTo("Initial simple case description"));
        assertThat(storedData.path("followUpMarker").asText(),
            equalTo(SimpleCaseConfiguration.FOLLOW_UP_CALLBACK_MARKER));
        // The handler returned no data, so the hook recorded against the case data CCD sent.
        assertThat(storedData.path("postEventHookOutcome").asText(), equalTo(SimpleCaseConfiguration
            .postEventHookOutcome(SimpleCaseConfiguration.STATE_ONLY_EVENT, SimpleCaseState.FOLLOW_UP)));
        assertThat(db.queryForObject(
            "select state from ccd.case_data where reference = :reference",
            Map.of("reference", simpleCaseRef),
            String.class
        ), equalTo(SimpleCaseState.FOLLOW_UP.name()));
        var auditData = mapper.readTree(db.queryForObject(
            """
            SELECT ce.data::text
              FROM ccd.case_event ce
              JOIN ccd.case_data cd ON cd.id = ce.case_data_id
             WHERE cd.reference = :reference
               AND ce.event_id = :eventId
            """,
            Map.of("reference", simpleCaseRef, "eventId", SimpleCaseConfiguration.STATE_ONLY_EVENT),
            String.class
        ));
        assertThat(auditData.path("subject").asText(), equalTo("Simple case subject"));
    }

    @SneakyThrows
    @Order(30)
    @Test
    @SuppressWarnings("unchecked")
    void simpleCaseCallbacksGivenByUrlAreCalledAtTheirEndpoints() {
        // The event's callbacks are set by URL on a ${SIMPLE_CASE_URL} placeholder the import resolves,
        // so CCD reaching UrlCallbackController shows the URLs survived generation verbatim. This case
        // type is decentralised, so CCD hands its submission to the service and calls only the
        // about-to-start and mid-event URLs itself.
        String user = "TEST_CASE_WORKER_USER@mailinator.com";
        String eventId = SimpleCaseConfiguration.URL_CALLBACKS_EVENT;
        UrlCallbackController.aboutToStartCalls = 0;
        UrlCallbackController.midEventCalls = 0;

        var startEvent = ccdApi.startEvent(getAuthorisation(user), getServiceAuth(), String.valueOf(simpleCaseRef),
            eventId);
        assertThat(UrlCallbackController.aboutToStartCalls, equalTo(1));
        Map<String, Object> data = new LinkedHashMap<>(
            mapper.convertValue(startEvent.getCaseDetails().getData(), new TypeReference<Map<String, Object>>() {}));
        data.put("followUpNote", "entered by the caseworker");

        // CCD identifies a wizard page by its event ID followed by its PageID, as XUI sends it.
        var validate = buildRequest(user, BASE_URL + "/case-types/" + SimpleCaseConfiguration.CASE_TYPE
            + "/validate?pageId=" + eventId + SimpleCaseConfiguration.URL_CALLBACKS_PAGE,
            HttpPost::new);
        withCcdAccept(validate, ACCEPT_CASE_DATA_VALIDATE);
        validate.setEntity(new StringEntity(mapper.writeValueAsString(Map.of(
            "data", data,
            "event_data", data,
            "event", Map.of("id", eventId),
            "event_token", startEvent.getToken(),
            "case_reference", String.valueOf(simpleCaseRef),
            "ignore_warning", false
        )), ContentType.APPLICATION_JSON));
        try (var response = HttpClientBuilder.create().build().execute(validate)) {
            var body = EntityUtils.toString(response.getEntity());
            assertThat("validate returned " + body, response.getStatusLine().getStatusCode(), equalTo(200));
            var validated = (Map<String, Object>) mapper.readValue(body, Map.class).get("data");
            assertThat(validated.get("description"), equalTo(UrlCallbackController.MID_EVENT_MARKER));
        }
        assertThat(UrlCallbackController.midEventCalls, equalTo(1));
    }

    @SneakyThrows
    @Order(33)
    @Test
    void simpleCaseCallbackReturningEmptyDataReplacesCaseData() {
        var request = prepareEventRequestForCase(
            simpleCaseRef,
            "TEST_CASE_WORKER_USER@mailinator.com",
            SimpleCaseConfiguration.EMPTY_DATA_EVENT,
            Map.of()
        );

        var response = HttpClientBuilder.create().build().execute(request);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(201));

        // As in CCD, data the callback returns replaces the case data even when it is empty.
        var storedData = storedCaseData(simpleCaseRef);
        assertThat(storedData.has("subject"), is(false));
        assertThat(storedData.has("description"), is(false));
        assertThat(storedData.has("followUpMarker"), is(false));
        // The handler set no state, so the hook took the state from the case details.
        assertThat(storedData.path("postEventHookOutcome").asText(), equalTo(SimpleCaseConfiguration
            .postEventHookOutcome(SimpleCaseConfiguration.EMPTY_DATA_EVENT, SimpleCaseState.FOLLOW_UP)));
    }

    private JsonNode storedCaseData(long reference) throws IOException {
        return mapper.readTree(db.queryForObject(
            "select data::text from ccd.case_data where reference = :reference",
            Map.of("reference", reference),
            String.class
        ));
    }

    @SneakyThrows
    private JsonNode simpleCaseEventData(long reference, String eventId) {
        return mapper.readTree(db.queryForObject(
            """
            SELECT ce.data::text
              FROM ccd.case_event ce
              JOIN ccd.case_data cd ON cd.id = ce.case_data_id
             WHERE cd.reference = :reference
               AND ce.event_id = :eventId
            """,
            Map.of("reference", reference, "eventId", eventId),
            String.class
        ));
    }

    @SuppressWarnings("unchecked")
    @Order(28)
    @Test
    void simpleCaseOptionsEventExposesFieldLevelDefinitionColumns() {
        var trigger = getAsCaseworker(
            BASE_URL + "/internal/case-types/" + SimpleCaseConfiguration.CASE_TYPE
                + "/event-triggers/" + SimpleCaseConfiguration.OPTIONS_CREATE_EVENT,
            ACCEPT_UI_START_CASE_TRIGGER
        );
        assertThat(trigger.get("can_save_draft"), equalTo(true));

        Map<String, Map<String, Object>> fields = new LinkedHashMap<>();
        ((List<Map<String, Object>>) trigger.get("case_fields"))
            .forEach(field -> fields.put((String) field.get("id"), field));

        var subject = fields.get("subject");
        assertThat(subject.get("label"), equalTo(SimpleCaseConfiguration.OPTIONS_SUBJECT_LABEL));
        assertThat(subject.get("hint_text"), equalTo(SimpleCaseConfiguration.OPTIONS_SUBJECT_HINT));
        assertThat(subject.get("publish"), equalTo(true));
        assertThat(subject.get("publish_as"), equalTo(SimpleCaseConfiguration.OPTIONS_SUBJECT_PUBLISH_AS));

        var description = fields.get("description");
        assertThat(description.get("show_condition"),
            equalTo(SimpleCaseConfiguration.OPTIONS_DESCRIPTION_SHOW_CONDITION));
        assertThat(description.get("retain_hidden_value"), equalTo(true));
        assertThat(description.get("show_summary_content_option"), equalTo(1));

        assertThat(fields.get("reviewDate").get("display_context_parameter"),
            equalTo(SimpleCaseConfiguration.REVIEW_DATE_FORMAT));
        assertThat(fields.get("followUpNote").get("publish"), equalTo(false));
        assertThat(fields.get("priority").get("value"), equalTo(SimpleCasePriority.URGENT.name()));
        assertThat(fields.get("allocatedJudge").get("value"),
            equalTo(Map.of("personalCode", SimpleCaseConfiguration.DEFAULT_JUDGE_PERSONAL_CODE)));
    }

    @SuppressWarnings("unchecked")
    @Order(28)
    @Test
    void simpleCaseTypeAndJurisdictionLevelDefinitionColumnsReachTheDataStore() {
        assertThat("Simple case must be created before case view assertions", simpleCaseRef, greaterThan(0L));

        var caseView = getAsCaseworker(BASE_URL + "/internal/cases/" + simpleCaseRef, ACCEPT_UI_CASE_VIEW);
        var caseType = (Map<String, Object>) caseView.get("case_type");
        assertThat(caseType.get("printEnabled"), equalTo(true));
        var state = (Map<String, Object>) caseView.get("state");
        assertThat(state.get("id"), equalTo(SimpleCaseState.FOLLOW_UP.name()));
        assertThat(state.get("description"), equalTo("Follow-up details recorded"));
        var tabIds = ((List<Map<String, Object>>) caseView.get("tabs")).stream()
            .map(tab -> tab.get("id"))
            .toList();
        assertThat(tabIds, containsInAnyOrder(SimpleCaseConfiguration.HISTORY_TAB, SimpleCaseConfiguration.CLAIM_TAB));

        var banners = getAsCaseworker(
            BASE_URL + "/internal/banners?ids=" + SimpleCaseConfiguration.JURISDICTION, ACCEPT_UI_BANNERS);
        var banner = ((List<Map<String, Object>>) banners.get("banners")).get(0);
        assertThat(banner.get("bannerEnabled"), equalTo(true));
        assertThat(banner.get("bannerDescription"), equalTo(SimpleCaseConfiguration.BANNER_DESCRIPTION));
        assertThat(banner.get("bannerUrl"), equalTo(SimpleCaseConfiguration.BANNER_URL));
        assertThat(banner.get("bannerUrlText"), equalTo(SimpleCaseConfiguration.BANNER_URL_TEXT));

        var uiConfigs = getAsCaseworker(
            BASE_URL + "/internal/jurisdiction-ui-configs?ids=" + SimpleCaseConfiguration.JURISDICTION,
            ACCEPT_UI_JURISDICTION_CONFIGS
        );
        var uiConfig = ((List<Map<String, Object>>) uiConfigs.get("configs")).get(0);
        assertThat(uiConfig.get("shuttered"), equalTo(true));
    }

    @SneakyThrows
    private Map<String, Object> getAsCaseworker(String url, String accept) {
        var get = buildRequest("TEST_CASE_WORKER_USER@mailinator.com", url, HttpGet::new);
        withCcdAccept(get, accept);
        try (var response = HttpClientBuilder.create().build().execute(get)) {
            var body = EntityUtils.toString(response.getEntity());
            assertThat(url + " returned " + body, response.getStatusLine().getStatusCode(), equalTo(200));
            return mapper.readValue(body, new TypeReference<>() {});
        }
    }

    @SneakyThrows
    @Order(34)
    @Test
    void retainAndDisposeTaskOnlyDeletesCasesMissingFromCcd() {
        assertThat("Simple case must be ready for disposal", simpleCaseRef, greaterThan(0L));
        long untouchedReference = 9999000000000012L;
        long unconfirmedReference = 9999000000000020L;
        long deletedReference = 9999000000000004L;
        db.update(
            """
            insert into ccd.case_data (
                id, reference, version, security_classification, jurisdiction, case_type_id, state, data, resolved_ttl
            ) values
            (
                :untouched, :untouched, 1, 'PUBLIC', :jurisdiction, :caseType, :untouchedState, '{}'::jsonb, null
            ),
            (
                :deleted, :deleted, 1, 'PUBLIC', :jurisdiction, :caseType, :deletedState, '{}'::jsonb,
                current_date - 1
            )
            """,
            Map.of(
                "untouched", untouchedReference,
                "deleted", deletedReference,
                "jurisdiction", SimpleCaseConfiguration.JURISDICTION,
                "caseType", SimpleCaseConfiguration.CASE_TYPE,
                "untouchedState", SimpleCaseState.CREATED.name(),
                "deletedState", SimpleCaseState.PendingDisposal.getId()
            )
        );
        long deletedCaseEventId = createAuditedCaseNote(deletedReference);
        assertThat(db.queryForObject(
            "select count(*) from ccd.audit_log where case_event_id = :eventId",
            Map.of("eventId", deletedCaseEventId),
            Integer.class
        ), equalTo(1));
        retainAndDisposePolicy.candidates(simpleCaseRef);
        String initialState = db.queryForObject(
            "select state from ccd.case_data where reference = :reference",
            Map.of("reference", simpleCaseRef),
            String.class
        );

        try {
            retainAndDisposeProperties.setMinimumCandidateCount(1);
            retainAndDisposeProperties.setMode(RetainAndDisposeProperties.Mode.LIVE);
            assertThat(assertThrows(IllegalStateException.class, retainAndDisposeTask::run).getMessage(),
                containsString("configured maximum percentage"));
            assertRetainAndDisposeDidNotMutate(simpleCaseRef, initialState, deletedReference);

            retainAndDisposeProperties.setMinimumCandidateCount(10);
            retainAndDisposeProperties.setMode(RetainAndDisposeProperties.Mode.DRY_RUN);
            retainAndDisposeTask.run();
            assertRetainAndDisposeDidNotMutate(simpleCaseRef, initialState, deletedReference);

            db.update(
                """
                insert into ccd.case_data (
                    id, reference, version, security_classification, jurisdiction, case_type_id, state, data
                ) values (
                    :reference, :reference, 1, 'PUBLIC', :jurisdiction, :caseType, :state, '{}'::jsonb
                )
                """,
                Map.of(
                    "reference", unconfirmedReference,
                    "jurisdiction", SimpleCaseConfiguration.JURISDICTION,
                    "caseType", SimpleCaseConfiguration.CASE_TYPE,
                    "state", SimpleCaseState.PendingDisposal.getId()
                )
            );
            retainAndDisposeProperties.setMode(RetainAndDisposeProperties.Mode.LIVE);
            assertThrows(IllegalStateException.class, retainAndDisposeTask::run);
            assertThat(db.queryForObject(
                "select count(*) from ccd.case_data where reference = :reference",
                Map.of("reference", deletedReference),
                Integer.class
            ), equalTo(1));
            assertThat(db.queryForObject(
                "select resolved_ttl is null from ccd.case_data where reference = :reference",
                Map.of("reference", unconfirmedReference),
                Boolean.class
            ), equalTo(true));
            db.update(
                "delete from ccd.case_data where reference = :reference",
                Map.of("reference", unconfirmedReference)
            );

            retainAndDisposeTask.run();
            assertThat(db.queryForObject(
                "select state from ccd.case_data where reference = :reference",
                Map.of("reference", simpleCaseRef),
                String.class
            ), equalTo(SimpleCaseState.PendingDisposal.getId()));
            // Neither disposal event has an about-to-submit callback, yet the post-event hook runs for
            // each and sees the state the event ends in rather than the one the case was in.
            assertThat(initialState, equalTo(SimpleCaseState.FOLLOW_UP.name()));
            assertThat(simpleCaseEventData(simpleCaseRef, RetainAndDisposePolicy.DISPOSAL_EVENT_ID)
                .path("postEventHookOutcome").asText(), equalTo(SimpleCaseConfiguration.postEventHookOutcome(
                    RetainAndDisposePolicy.DISPOSAL_EVENT_ID, SimpleCaseState.PendingDisposal)));
            assertThat(storedCaseData(simpleCaseRef).path("postEventHookOutcome").asText(),
                equalTo(SimpleCaseConfiguration.postEventHookOutcome(
                    RetainAndDisposePolicy.CONFIRM_DISPOSAL_EVENT_ID, SimpleCaseState.PendingDisposal)));
            assertThat(db.queryForObject(
                "select resolved_ttl = current_date from ccd.case_data where reference = :reference",
                Map.of("reference", simpleCaseRef),
                Boolean.class
            ), equalTo(true));
            assertThat(db.queryForObject(
                "select state from ccd.case_data where reference = :reference",
                Map.of("reference", untouchedReference),
                String.class
            ), equalTo(SimpleCaseState.CREATED.name()));
            assertThat(db.queryForObject(
                "select count(*) from ccd.case_data where reference = :reference",
                Map.of("reference", deletedReference),
                Integer.class
            ), equalTo(0));
            assertThat(db.queryForObject(
                "select count(*) from case_notes where reference = :reference",
                Map.of("reference", deletedReference),
                Integer.class
            ), equalTo(0));
            assertThat(db.queryForObject(
                "select count(*) from ccd.case_event where id = :eventId",
                Map.of("eventId", deletedCaseEventId),
                Integer.class
            ), equalTo(0));
            assertThat(db.queryForObject(
                "select count(*) from ccd.audit_log where case_event_id = :eventId",
                Map.of("eventId", deletedCaseEventId),
                Integer.class
            ), equalTo(0));
        } finally {
            retainAndDisposeProperties.setMode(RetainAndDisposeProperties.Mode.LIVE);
            retainAndDisposeProperties.setMinimumCandidateCount(10);
            retainAndDisposePolicy.candidates();
            db.update(
                "delete from ccd.case_data where reference in (:references)",
                Map.of("references", List.of(untouchedReference, unconfirmedReference, deletedReference))
            );
        }
    }

    private void assertRetainAndDisposeDidNotMutate(long candidateReference, String candidateState,
                                                      long pendingDisposalReference) {
        assertThat(db.queryForObject(
            "select state from ccd.case_data where reference = :reference",
            Map.of("reference", candidateReference),
            String.class
        ), equalTo(candidateState));
        assertThat(db.queryForObject(
            "select count(*) from ccd.case_data where reference = :reference",
            Map.of("reference", pendingDisposalReference),
            Integer.class
        ), equalTo(1));
    }

    private long createAuditedCaseNote(long reference) {
        return transactionTemplate.execute(status -> {
            Long caseEventId = db.getJdbcTemplate().queryForObject(
                """
                select set_config(
                    'ccd.case_event_id',
                    nextval('ccd.case_event_id_seq')::text,
                    true
                )::bigint
                """,
                Long.class
            );
            db.update(
                "insert into case_notes(reference, author, note) values (:reference, 'disposer', 'dispose me')",
                Map.of("reference", reference)
            );
            db.update(
                """
                insert into ccd.case_event (
                  id, security_classification, case_data_id, case_type_version, event_id, user_id,
                  case_type_id, state_id, data, user_first_name, user_last_name, event_name,
                  state_name, version, case_revision, idempotency_key
                ) values (
                  :id, 'PUBLIC', :reference, 1, 'audit-disposal-test', 'disposer', :caseType,
                  :state, '{}'::jsonb, 'Test', 'Disposer', 'Audit disposal test', :state, 1, 1, :key
                )
                """,
                Map.of(
                    "id", caseEventId,
                    "reference", reference,
                    "caseType", SimpleCaseConfiguration.CASE_TYPE,
                    "state", SimpleCaseState.PendingDisposal.getId(),
                    "key", UUID.randomUUID()
                )
            );
            return caseEventId;
        });
    }

    private int auditCountForCase(long reference) {
        return db.queryForObject(
            """
            select count(*)
            from ccd.audit_log audit
            join ccd.case_event event on event.id = audit.case_event_id
            join ccd.case_data case_data on case_data.id = event.case_data_id
            where case_data.reference = :reference
            """,
            Map.of("reference", reference),
            Integer.class
        );
    }

    @SneakyThrows
    @Order(28)
    @Test
    void persistenceEndpointRejectsUnknownCaseType() {
        Map<String, Object> caseDetails = new LinkedHashMap<>();
        caseDetails.put("id", caseRef);
        caseDetails.put("jurisdiction", NoFaultDivorce.JURISDICTION);
        caseDetails.put("case_type_id", NoFaultDivorce.getCaseType());
        caseDetails.put("state", "Submitted");
        caseDetails.put("case_data", Map.of());

        Map<String, Object> payload = Map.of(
            "case_details", caseDetails,
            "event_details", Map.of(
                "case_type", "UNKNOWN_CASE",
                "event_id", "caseworker-add-note"
            )
        );

        var request = new HttpPost(SERVICE_BASE_URL + "/ccd-persistence/cases");
        request.addHeader("Content-Type", "application/json");
        request.addHeader("Authorization", getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"));
        request.addHeader("Idempotency-Key", UUID.randomUUID().toString());
        request.setEntity(new StringEntity(mapper.writeValueAsString(payload), ContentType.APPLICATION_JSON));

        var response = HttpClientBuilder.create().build().execute(request);
        var responseBody = EntityUtils.toString(response.getEntity());
        assertThat(response.getStatusLine().getStatusCode(), equalTo(400));
        JsonNode errorPayload = mapper.readTree(responseBody);
        assertThat(errorPayload.path("status").asInt(), equalTo(400));
    }

    private Map<String, Object> queryCurrentOutboxRow(String caseId) {
        return db.queryForMap(
            "SELECT o.status::text AS status, h.response_code AS last_response_code"
                + " FROM ccd.task_outbox o"
                + " LEFT JOIN LATERAL ("
                + "     SELECT response_code"
                + "     FROM ccd.task_outbox_history h"
                + "     WHERE h.task_outbox_id = o.id"
                + "     ORDER BY h.id DESC LIMIT 1"
                + " ) h ON true"
                + " WHERE o.case_id = CAST(:caseId AS bigint)"
                + " ORDER BY o.id DESC LIMIT 1",
            Map.of("caseId", caseId)
        );
    }

    private Map<String, Object> queryLatestCurrentOutboxRow(String caseId, TaskAction action) {
        return db.queryForMap(
            "SELECT o.status::text AS status, h.response_code AS last_response_code"
                + " FROM ccd.task_outbox o"
                + " LEFT JOIN LATERAL ("
                + "     SELECT response_code"
                + "     FROM ccd.task_outbox_history h"
                + "     WHERE h.task_outbox_id = o.id"
                + "     ORDER BY h.id DESC LIMIT 1"
                + " ) h ON true"
                + " WHERE o.case_id = CAST(:caseId AS bigint)"
                + " AND o.requested_action = :action::ccd.task_action"
                + " ORDER BY o.id DESC LIMIT 1",
            Map.of("caseId", caseId, "action", action.getId())
        );
    }

    private JsonNode fetchElasticsearchDocument(long caseDataId) throws IOException {
        var request = new HttpGet(ELASTICSEARCH_BASE_URL + "/e2e_cases/_doc/" + caseDataId);
        try (var response = HttpClientBuilder.create().build().execute(request)) {
            int statusCode = response.getStatusLine().getStatusCode();
            assertThat("Elasticsearch document should exist for case " + caseDataId, statusCode, equalTo(200));

            var payload = mapper.readTree(EntityUtils.toString(response.getEntity()));
            var source = payload.path("_source");
            assertThat("Elasticsearch document should contain _source", source.isMissingNode(), is(false));
            return source;
        }
    }

    private void pushElasticsearchDocument(long caseDataId, int revision, JsonNode document) throws IOException {
        ObjectNode payload = document.deepCopy();
        payload.put("case_revision", revision);

        var request = new HttpPut(String.format(
            "%s/e2e_cases/_doc/%d?version_type=external_gte&version=%d",
            ELASTICSEARCH_BASE_URL,
            caseDataId,
            revision
        ));
        request.setEntity(new StringEntity(mapper.writeValueAsString(payload), ContentType.APPLICATION_JSON));

        try (var response = HttpClientBuilder.create().build().execute(request)) {
            int status = response.getStatusLine().getStatusCode();
            assertThat("Elasticsearch document push should succeed", status, anyOf(equalTo(200), equalTo(201)));
            EntityUtils.consumeQuietly(response.getEntity());
        }
    }

    private int fetchRevisionFromElasticsearch(long caseDataId) throws IOException {
        return fetchElasticsearchDocument(caseDataId).path("case_revision").asInt(-1);
    }

    @SneakyThrows
    @Order(100)
    @Test
    void casePointerRemainsImmutable() {
        try (Connection connection = cftlib().getConnection(Database.Datastore);
             PreparedStatement statement = connection.prepareStatement("""
                SELECT state,
                       data::text AS data,
                       data_classification::text AS data_classification,
                       supplementary_data::text AS supplementary_data,
                       security_classification,
                       last_state_modified_date,
                       resolved_ttl,
                       created_date,
                       last_modified,
                       version
                   FROM case_data
                  WHERE reference = ?
                    AND security_classification = 'RESTRICTED'
                """)) {
            statement.setLong(1, caseRef);

            try (ResultSet rs = statement.executeQuery()) {
                assertThat("Expected case pointer to exist for case " + caseRef, rs.next(), is(true));

                assertThat("Case pointer state must remain blank", rs.getString("state"), equalTo(""));

                var dataNode = mapper.readTree(rs.getString("data"));
                assertThat("Case pointer data must remain empty", dataNode.isObject() && dataNode.isEmpty(), is(true));

                var classificationNode = mapper.readTree(rs.getString("data_classification"));
                assertThat("Case pointer data classification must remain empty",
                    classificationNode.isObject() && classificationNode.isEmpty(), is(true));

                assertThat("Case pointer must not record supplementary data",
                    rs.getString("supplementary_data"), is(nullValue()));

                assertThat("Case pointer security classification must remain RESTRICTED",
                    rs.getString("security_classification"), equalTo("RESTRICTED"));

                var createdTimestamp = rs.getTimestamp("created_date");
                assertThat("Case pointer should report its creation timestamp", createdTimestamp, is(notNullValue()));

                var lastStateModified = rs.getTimestamp("last_state_modified_date");
                assertThat("Case pointer must not set last_state_modified_date", lastStateModified, is(nullValue()));

                assertThat("Case pointer must not set a resolved TTL", rs.getDate("resolved_ttl"), is(nullValue()));

                var lastModified = rs.getTimestamp("last_modified");
                if (lastModified != null) {
                    var delta = Duration.between(createdTimestamp.toInstant(), lastModified.toInstant()).abs();
                    assertThat("Case pointer last_modified should remain at initial value",
                        delta, lessThanOrEqualTo(Duration.ofSeconds(1)));
                }
            }
        }
    }

    @SneakyThrows
    @Order(210)
    @Test
    void dispatchesJsonDefinitionCallbacksToSpringController() {
        // An empty error_message_override is not a rejection.
        for (String caseType : jsonLegacyCaseTypes()) {
            for (String note : List.of("json-legacy-normal", "json-legacy-empty-override")) {
                BaseJsonLegacyController.reset();

                var response = submitJsonLegacyEventForCaseType(caseType, Map.of("note", note), 201);

                @SuppressWarnings("unchecked")
                Map<String, Object> data = (Map<String, Object>) response.get("data");
                assertThat(data.get("setInAboutToSubmit"), equalTo(BaseJsonLegacyController.MARKER));

                @SuppressWarnings("unchecked")
                Map<String, Object> afterSubmit =
                    (Map<String, Object>) response.get("after_submit_callback_response");
                assertThat(afterSubmit.get("confirmation_header"),
                    equalTo(BaseJsonLegacyController.CONFIRMATION_HEADER));
                assertThat(afterSubmit.get("confirmation_body"),
                    equalTo(BaseJsonLegacyController.CONFIRMATION_BODY));

                assertThat(BaseJsonLegacyController.aboutToSubmitAttempts, equalTo(1));
                assertThat(BaseJsonLegacyController.aboutToSubmitSawAuthorisation, is(true));
                assertThat(BaseJsonLegacyController.aboutToSubmitSawServiceAuthorisation, is(true));
                assertThat(BaseJsonLegacyController.submittedAttempts, equalTo(1));
                assertThat(BaseJsonLegacyController.submittedSawCommittedData, is(true));
            }
        }
    }

    @SneakyThrows
    @Order(219)
    @Test
    void carriesClientContextThroughJsonDefinitionCallbacksAndBackToTheFrontend() {
        // As ExUI sends it, and as data-store merges a callback's context into it.
        String frontend = Base64.getEncoder().encodeToString("{\"selectedPartyId\":\"party-1\"}".getBytes());
        var merged = mapper.readTree(
            "{\"selectedPartyId\":\"party-1\",\"client_context\":{\"user_task\":{\"complete_task\":true}}}");
        BaseJsonLegacyController.reset();

        var request = prepareEventRequestForCase(
            jsonLegacyCaseRef(JsonLegacyCcdConfig.CASE_TYPE_A),
            "TEST_CASE_WORKER_USER@mailinator.com",
            JSON_LEGACY_EVENT_ID,
            Map.of("note", BaseJsonLegacyController.CLIENT_CONTEXT_NOTE)
        );
        request.addHeader("Client-Context", frontend);
        try (var response = HttpClientBuilder.create().build().execute(request)) {
            assertThat(response.getStatusLine().getStatusCode(), equalTo(201));
            assertThat("about-to-submit is sent the frontend's context",
                BaseJsonLegacyController.aboutToSubmitClientContext, equalTo(frontend));
            assertThat("submitted is sent the context merged with what about-to-submit returned",
                decodedContext(BaseJsonLegacyController.submittedClientContext), equalTo(merged));
            assertThat("the frontend gets the merged context back",
                decodedContext(response.getFirstHeader("Client-Context").getValue()), equalTo(merged));
        }
    }

    @SneakyThrows
    private JsonNode decodedContext(String context) {
        String unbracketed = context.replaceAll("^\\[|\\]$", "");
        return mapper.readTree(Base64.getDecoder().decode(unbracketed));
    }

    @SneakyThrows
    @Order(211)
    @Test
    void aboutToSubmitErrorsRollbackJsonLegacySubmission() {
        String override = BaseJsonLegacyController.ERROR_MESSAGE_OVERRIDE;
        Map<String, List<String>> expectedErrors = Map.of(
            "json-legacy-error", List.of("JSON legacy validation error"),
            "json-legacy-error-override", List.of(override),
            "json-legacy-errors-and-override", List.of(override, "JSON legacy validation error")
        );
        for (String caseType : jsonLegacyCaseTypes()) {
            for (var expected : expectedErrors.entrySet()) {
                BaseJsonLegacyController.reset();
                String before = storedData(caseType);

                var response = submitJsonLegacyEventForCaseType(caseType, Map.of("note", expected.getKey()), 422);

                @SuppressWarnings("unchecked")
                List<String> callbackErrors = (List<String>) response.get("callbackErrors");
                assertThat(callbackErrors, equalTo(expected.getValue()));
                assertThat(storedData(caseType), equalTo(before));
                assertThat(BaseJsonLegacyController.aboutToSubmitAttempts, equalTo(1));
                assertThat(BaseJsonLegacyController.submittedAttempts, equalTo(0));
            }
        }
    }

    @SneakyThrows
    @Order(212)
    @Test
    void jsonDefinitionEventWithoutCallbacksIsTriggerable() {
        for (String caseType : jsonLegacyCaseTypes()) {
            BaseJsonLegacyController.reset();

            var response = submitJsonLegacyEventForCaseType(
                caseType,
                JSON_LEGACY_NO_CALLBACK_EVENT_ID,
                Map.of("setInMidEvent", "json-legacy-no-callback"),
                201
            );

            @SuppressWarnings("unchecked")
            Map<String, Object> data = (Map<String, Object>) response.get("data");
            assertThat(data.get("setInMidEvent"), equalTo("json-legacy-no-callback"));
            assertThat(BaseJsonLegacyController.aboutToSubmitAttempts, equalTo(0));
            assertThat(BaseJsonLegacyController.submittedAttempts, equalTo(0));
        }
    }

    @SneakyThrows
    @Order(213)
    @Test
    void jsonDefinitionSubmittedCallbackCanBeInvokedOverHttp() {
        HttpServer externalCallbackServer = startExternalSubmittedCallbackServer();
        try {
            for (String caseType : jsonLegacyCaseTypes()) {
                BaseJsonLegacyController.reset();

                var response = submitJsonLegacyEventForCaseType(
                    caseType,
                    JSON_LEGACY_EXTERNAL_SUBMITTED_EVENT_ID,
                    Map.of("setInMidEvent", "json-legacy-external-submitted"),
                    201
                );

                @SuppressWarnings("unchecked")
                Map<String, Object> afterSubmit =
                    (Map<String, Object>) response.get("after_submit_callback_response");
                assertThat(afterSubmit.get("confirmation_header"),
                    equalTo(BaseJsonLegacyController.EXTERNAL_CONFIRMATION_HEADER));
                assertThat(afterSubmit.get("confirmation_body"),
                    equalTo(BaseJsonLegacyController.EXTERNAL_CONFIRMATION_BODY));

                assertThat(BaseJsonLegacyController.aboutToSubmitAttempts, equalTo(0));
                assertThat(BaseJsonLegacyController.externalSubmittedAttempts, equalTo(1));
                assertThat(BaseJsonLegacyController.externalSubmittedSawAuthorisation, is(true));
                assertThat(BaseJsonLegacyController.externalSubmittedSawServiceAuthorisation, is(true));
            }
        } finally {
            externalCallbackServer.stop(0);
        }
    }

    @SneakyThrows
    private HttpServer startExternalSubmittedCallbackServer() {
        HttpServer server = HttpServer.create(
            new InetSocketAddress(EXTERNAL_CALLBACK_HOST, EXTERNAL_CALLBACK_PORT),
            0
        );
        server.createContext("/", exchange -> {
            try {
                if (!"POST".equals(exchange.getRequestMethod())) {
                    exchange.sendResponseHeaders(405, -1);
                    return;
                }

                BaseJsonLegacyController.externalSubmittedAttempts++;
                BaseJsonLegacyController.externalSubmittedSawAuthorisation =
                    hasText(exchange.getRequestHeaders().getFirst("Authorization"));
                BaseJsonLegacyController.externalSubmittedSawServiceAuthorisation =
                    hasText(exchange.getRequestHeaders().getFirst("ServiceAuthorization"));

                byte[] body = mapper.writeValueAsBytes(Map.of(
                    "confirmation_header", BaseJsonLegacyController.EXTERNAL_CONFIRMATION_HEADER,
                    "confirmation_body", BaseJsonLegacyController.EXTERNAL_CONFIRMATION_BODY
                ));
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            } finally {
                exchange.close();
            }
        });
        server.start();
        return server;
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    @SneakyThrows
    @Order(214)
    @Test
    void legacyJsonCallbackAddsAcasStyleDocumentAndSdkAttachesIt() {
        BaseJsonLegacyController.reset();

        Map<String, Object> existingDocument = BaseJsonLegacyController.acasDocumentCollectionItem(
            "event-input-acas-document",
            BaseJsonLegacyController.EVENT_INPUT_DOCUMENT_ID
        );

        var response = submitJsonLegacyEventForCaseType(
            JsonLegacyCcdConfig.CASE_TYPE_A,
            Map.of(
                "note", BaseJsonLegacyController.ACAS_DOCUMENT_NOTE,
                "documentCollection", List.of(existingDocument)
            ),
            201
        );

        assertThat(BaseJsonLegacyController.aboutToSubmitAttempts, equalTo(1));

        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) response.get("data");
        JsonNode responseData = mapper.valueToTree(data);
        assertThat(responseData.findValues("document_hash"), is(empty()));
        assertThat(responseData.toString(), containsString(BaseJsonLegacyController.EVENT_INPUT_DOCUMENT_ID));
        assertThat(responseData.toString(), containsString(BaseJsonLegacyController.CALLBACK_DOCUMENT_ID));

        JsonNode storedData = mapper.readTree(storedData(JsonLegacyCcdConfig.CASE_TYPE_A));
        assertThat(storedData.findValues("document_hash"), is(empty()));
        assertThat(storedData.toString(), containsString(BaseJsonLegacyController.EVENT_INPUT_DOCUMENT_ID));
        assertThat(storedData.toString(), containsString(BaseJsonLegacyController.CALLBACK_DOCUMENT_ID));

        JsonNode cdamDocument = fetchCdamDocument(BaseJsonLegacyController.CALLBACK_DOCUMENT_ID);
        assertThat(cdamDocument.path("metadata").path("case_type_id").asText(),
            equalTo(JsonLegacyCcdConfig.CASE_TYPE_A));
        assertThat(cdamDocument.path("metadata").path("jurisdiction").asText(), equalTo("EMPLOYMENT"));
    }

    @SneakyThrows
    private JsonNode fetchCdamDocument(String documentId) {
        var request = new HttpGet(CDAM_BASE_URL + "/cases/documents/" + documentId);
        request.addHeader("Authorization", getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"));
        request.addHeader("ServiceAuthorization", cftlib().generateDummyS2SToken("nfdiv_case_api"));

        try (CloseableHttpResponse response = HttpClientBuilder.create().build().execute(request)) {
            String responseBody = EntityUtils.toString(response.getEntity());
            assertThat("CDAM document metadata response: " + responseBody,
                response.getStatusLine().getStatusCode(), equalTo(200));
            return mapper.readTree(responseBody);
        }
    }

    @SneakyThrows
    @Order(215)
    @Test
    void legacyJsonCallbackAddsDocumentWithNullHashAndSdkAttachesIt() {
        BaseJsonLegacyController.reset();

        var response = submitJsonLegacyEventForCaseType(
            JsonLegacyCcdConfig.CASE_TYPE_A,
            Map.of("note", BaseJsonLegacyController.ACAS_DOCUMENT_WITH_NULL_HASH_NOTE),
            201
        );

        assertThat(BaseJsonLegacyController.aboutToSubmitAttempts, equalTo(1));

        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) response.get("data");
        JsonNode responseData = mapper.valueToTree(data);
        assertThat(responseData.findValues("document_hash"), is(empty()));
        assertThat(responseData.toString(), containsString(BaseJsonLegacyController.NULL_HASH_CALLBACK_DOCUMENT_ID));

        JsonNode storedData = mapper.readTree(storedData(JsonLegacyCcdConfig.CASE_TYPE_A));
        assertThat(storedData.findValues("document_hash"), is(empty()));
        assertThat(storedData.toString(), containsString(BaseJsonLegacyController.NULL_HASH_CALLBACK_DOCUMENT_ID));

        JsonNode cdamDocument = fetchCdamDocument(BaseJsonLegacyController.NULL_HASH_CALLBACK_DOCUMENT_ID);
        assertThat(cdamDocument.path("metadata").path("case_type_id").asText(),
            equalTo(JsonLegacyCcdConfig.CASE_TYPE_A));
        assertThat(cdamDocument.path("metadata").path("jurisdiction").asText(), equalTo("EMPLOYMENT"));
    }

    @SneakyThrows
    @Order(216)
    @Test
    void submittedRetriesAndDuplicateJsonLegacySubmissionDoesNotReRun() {
        for (String caseType : jsonLegacyCaseTypes()) {
            BaseJsonLegacyController.reset();
            long caseRef = jsonLegacyCaseRef(caseType);
            var startEvent = ccdApi.startEvent(
                getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com"),
                getServiceAuth(),
                String.valueOf(caseRef),
                JSON_LEGACY_EVENT_ID
            );
            Map<String, Object> data = new LinkedHashMap<>(
                mapper.convertValue(startEvent.getCaseDetails().getData(), new TypeReference<Map<String, Object>>() {})
            );
            data.put("note", "json-legacy-retry");

            var request = prepareEventRequestWithToken(
                "TEST_CASE_WORKER_USER@mailinator.com",
                JSON_LEGACY_EVENT_ID,
                data,
                startEvent.getToken(),
                caseRef
            );
            var firstResponse = HttpClientBuilder.create().build().execute(request);
            assertThat(firstResponse.getStatusLine().getStatusCode(), equalTo(201));
            assertThat(BaseJsonLegacyController.submittedAttempts, equalTo(3));

            var duplicateRequest = prepareEventRequestWithToken(
                "TEST_CASE_WORKER_USER@mailinator.com",
                JSON_LEGACY_EVENT_ID,
                data,
                startEvent.getToken(),
                caseRef
            );
            var duplicateResponse = HttpClientBuilder.create().build().execute(duplicateRequest);
            assertThat(duplicateResponse.getStatusLine().getStatusCode(), equalTo(201));
            assertThat(BaseJsonLegacyController.submittedAttempts, equalTo(3));
        }
    }

    @SneakyThrows
    @Order(217)
    @Test
    void jsonDefinitionAuditHistoryUsesStateLabel() {
        for (String caseType : jsonLegacyCaseTypes()) {
            long caseRef = jsonLegacyCaseRef(caseType);

            var get = buildRequest(
                "TEST_CASE_WORKER_USER@mailinator.com",
                BASE_URL + "/cases/" + caseRef + "/events",
                HttpGet::new);
            withCcdAccept(get, ACCEPT_CASE_EVENTS);

            var response = HttpClientBuilder.create().build().execute(get);
            Map<String, Object> result =
                mapper.readValue(EntityUtils.toString(response.getEntity()), new TypeReference<>() {});

            assertThat(response.getStatusLine().getStatusCode(), equalTo(200));
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> auditEvents = (List<Map<String, Object>>) result.get("auditEvents");
            assertThat(auditEvents, is(not(empty())));

            Map<String, Object> createdEvent = auditEvents.getLast();
            assertThat(createdEvent.get("state_id"), equalTo("Submitted"));
            assertThat(createdEvent.get("state_name"), equalTo(JSON_LEGACY_SUBMITTED_STATE_LABEL));
        }
    }

    @SneakyThrows
    @Order(218)
    @Test
    void javaEventOverridesMatchingJsonBackedEvent() {
        for (String caseType : jsonLegacyCaseTypes()) {
            var response = submitJsonLegacyEventForCaseType(
                caseType,
                JsonLegacyJavaOverrideEvent.EVENT_ID,
                Map.of("setInMidEvent", "submitted-to-java-override"),
                201
            );

            @SuppressWarnings("unchecked")
            Map<String, Object> data = (Map<String, Object>) response.get("data");
            assertThat(
                data.get("setInAboutToSubmit"),
                equalTo(JsonLegacyJavaOverrideEvent.MARKER)
            );
        }
    }

    private Map<String, Object> submitJsonLegacyEvent(Map<String, ?> data, int expectedStatus) throws Exception {
        return submitJsonLegacyEvent(JsonLegacyCcdConfig.CASE_TYPE_A, JSON_LEGACY_EVENT_ID, data, expectedStatus);
    }

    private Map<String, Object> submitJsonLegacyEventForCaseType(String caseType,
                                                                  Map<String, ?> data,
                                                                  int expectedStatus) throws Exception {
        return submitJsonLegacyEvent(caseType, JSON_LEGACY_EVENT_ID, data, expectedStatus);
    }

    private Map<String, Object> submitJsonLegacyEvent(String eventId,
                                                       Map<String, ?> data,
                                                       int expectedStatus) throws Exception {
        return submitJsonLegacyEvent(JsonLegacyCcdConfig.CASE_TYPE_A, eventId, data, expectedStatus);
    }

    private Map<String, Object> submitJsonLegacyEventForCaseType(String caseType,
                                                                  String eventId,
                                                                  Map<String, ?> data,
                                                                  int expectedStatus) throws Exception {
        return submitJsonLegacyEvent(caseType, eventId, data, expectedStatus);
    }

    private Map<String, Object> submitJsonLegacyEvent(String caseType,
                                                       String eventId,
                                                       Map<String, ?> data,
                                                       int expectedStatus) throws Exception {
        var response = HttpClientBuilder.create().build().execute(
            prepareEventRequestForCase(
                jsonLegacyCaseRef(caseType),
                "TEST_CASE_WORKER_USER@mailinator.com",
                eventId,
                data
            )
        );
        assertThat(response.getStatusLine().getStatusCode(), equalTo(expectedStatus));
        return mapper.readValue(EntityUtils.toString(response.getEntity()), new TypeReference<>() {});
    }

    private String storedData() {
        return storedData(JsonLegacyCcdConfig.CASE_TYPE_A);
    }

    private String storedData(String caseType) {
        return db.queryForObject(
            "select data::text from ccd.case_data where reference = :reference",
            Map.of("reference", jsonLegacyCaseRef(caseType)),
            String.class
        );
    }

    private long jsonLegacyCaseRef() {
        return jsonLegacyCaseRef(JsonLegacyCcdConfig.CASE_TYPE_A);
    }

    private long jsonLegacyCaseRef(String caseType) {
        if (JsonLegacyCcdConfig.CASE_TYPE_A.equals(caseType)) {
            if (jsonLegacyCaseTypeACaseRef == 0) {
                jsonLegacyCaseTypeACaseRef = createJsonLegacyCase(caseType);
            }
            return jsonLegacyCaseTypeACaseRef;
        } else if (JsonLegacyCcdConfig.CASE_TYPE_B.equals(caseType)) {
            if (jsonLegacyCaseTypeBCaseRef == 0) {
                jsonLegacyCaseTypeBCaseRef = createJsonLegacyCase(caseType);
            }
            return jsonLegacyCaseTypeBCaseRef;
        }
        throw new IllegalArgumentException("Unsupported JSON legacy case type: " + caseType);
    }

    private List<String> jsonLegacyCaseTypes() {
        return List.of(JsonLegacyCcdConfig.CASE_TYPE_A, JsonLegacyCcdConfig.CASE_TYPE_B);
    }

    @SneakyThrows
    private long createJsonLegacyCase(String caseType) {
        String userToken = getAuthorisation("TEST_CASE_WORKER_USER@mailinator.com");
        String serviceToken = getServiceAuth();
        String userId = idam.getUserInfo(userToken).getUid();

        var start = ccdApi.startForCaseworker(
            userToken,
            serviceToken,
            userId,
            NoFaultDivorce.JURISDICTION,
            caseType,
            JSON_LEGACY_CREATE_EVENT_ID
        );

        CaseDataContent content = CaseDataContent.builder()
            .eventToken(start.getToken())
            .event(Event.builder()
                .id(JSON_LEGACY_CREATE_EVENT_ID)
                .summary("")
                .description("")
                .build())
            .data(Map.of("setInMidEvent", "json-legacy-create"))
            .build();

        CaseDetails result = ccdApi.submitForCaseworker(
            userToken,
            serviceToken,
            userId,
            NoFaultDivorce.JURISDICTION,
            caseType,
            true,
            content
        );
        return Long.parseLong(result.getId().toString());
    }

    @Order(35)
    @Test
    public void externalEventExchangesAPayloadThroughCcd() throws Exception {
        var offered = exuiTriggers(caseRef);
        assertThat("EXUI offers an external event like any other", offered, hasItem(ExternalGreetingEvent.GREETING.id()));
        assertThat("unless the service's show condition hides it", offered,
            not(hasItem(ExternalGreetingEvent.FAREWELL.id())));

        var caseworker = idam.getUserInfo(getAuthorisation(EXTERNAL_EVENT_USER)).getUid();
        var start = startExternalEvent(caseRef, ExternalGreetingEvent.GREETING.id());

        var started = mapper.readValue((String) start.getCaseDetails().getData().get("sdkEventPayload"),
            ExternalGreetingEvent.Greeting.class);
        assertThat("the start handler is told who is starting", started,
            equalTo(new ExternalGreetingEvent.Greeting("hello " + caseworker)));

        var response = submitExternalEvent(caseRef, ExternalGreetingEvent.GREETING.id(), start.getToken(),
            mapper.writeValueAsString(new ExternalGreetingEvent.Reply("hello back")));

        assertThat(response.getStatusLine().getStatusCode(), equalTo(201));
        assertThat("the handler's after-commit work runs once the event has committed",
            greetingEvent.lastAfterCommit, equalTo(new ExternalGreetingEvent.AfterCommitSighting(false, "hello back")));
        assertThat("and can run a system event", db.queryForObject("""
            select count(*) from ccd.case_event ce join ccd.case_data cd on cd.id = ce.case_data_id
            where cd.reference = :reference and ce.event_id = :event
            """, Map.of("reference", caseRef, "event", ExternalGreetingEvent.GREETING_ACKNOWLEDGED), Integer.class),
            equalTo(1));
        var history = getLatestAuditEvent(EXTERNAL_EVENT_USER, caseRef, ExternalGreetingEvent.GREETING.id());
        assertThat(history.get("summary"), equalTo("hello back"));
        assertThat("the submit handler is told who submitted", history.get("description"),
            equalTo("Greeted by " + caseworker));
        var storesPayload = db.queryForObject(
            "select jsonb_exists(data, 'sdkEventPayload') from ccd.case_data where reference = :ref",
            Map.of("ref", caseRef), Boolean.class);
        assertThat(storesPayload, equalTo(false));
    }

    @Order(36)
    @Test
    public void externalEventStartIsSentTheFrontendsClientContext() throws Exception {
        String json = mapper.writeValueAsString(new ExternalGreetingEvent.Addressee("Sam"));
        // As a service's own frontend sends it, and base64-encoded, as XUI sends it.
        for (String header : List.of(json, Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8)))) {
            var get = buildRequest(EXTERNAL_EVENT_USER, "http://localhost:4452/cases/" + caseRef + "/event-triggers/"
                + ExternalGreetingEvent.GREETING.id() + "?ignore-warning=false", HttpGet::new);
            withCcdAccept(get, "*/*");
            get.addHeader("Client-Context", header);

            var response = HttpClientBuilder.create().build().execute(get);

            assertThat(response.getStatusLine().getStatusCode(), equalTo(200));
            var start = mapper.readTree(EntityUtils.toString(response.getEntity()));
            var started = mapper.readValue(
                start.path("case_details").path("case_data").path("sdkEventPayload").asText(),
                ExternalGreetingEvent.Greeting.class);
            assertThat("CCD passes the frontend's client context on to the start", started,
                equalTo(new ExternalGreetingEvent.Greeting("hello Sam")));
        }
    }

    @Order(37)
    @Test
    public void externalEventRejectionReachesTheFrontendAndChangesNothing() throws Exception {
        var revision = caseDataRevision();
        var audits = auditCountForCase(caseRef);
        var notes = caseNoteCount(caseRef);
        var start = startExternalEvent(caseRef, ExternalGreetingEvent.GREETING.id());
        greetingEvent.lastAfterCommit = null;

        var response = submitExternalEvent(caseRef, ExternalGreetingEvent.GREETING.id(), start.getToken(),
            mapper.writeValueAsString(new ExternalGreetingEvent.Reply(" ")));

        assertThat(response.getStatusLine().getStatusCode(), equalTo(422));
        var body = mapper.readValue(EntityUtils.toString(response.getEntity()), Map.class);
        assertThat(body.get("callbackErrors"), equalTo(List.of("Say something")));
        assertThat(caseDataRevision(), equalTo(revision));
        assertThat(auditCountForCase(caseRef), equalTo(audits));
        assertThat("the note written before the rejection was thrown is rolled back",
            caseNoteCount(caseRef), equalTo(notes));
        assertThat("nothing registered to run after the commit runs", greetingEvent.lastAfterCommit, nullValue());
    }

    private int caseNoteCount(long reference) {
        return db.queryForObject("select count(*) from case_notes where reference = :ref",
            Map.of("ref", reference), Integer.class);
    }

    @Order(38)
    @Test
    public void externalEventRefusesAPayloadItCannotRead() throws Exception {
        var revision = caseDataRevision();
        var audits = auditCountForCase(caseRef);

        for (String unreadable : new String[] {"not json", "[1, 2]", "null", null}) {
            var start = startExternalEvent(caseRef, ExternalGreetingEvent.GREETING.id());
            var response = submitExternalEvent(caseRef, ExternalGreetingEvent.GREETING.id(), start.getToken(),
                unreadable);

            assertThat("payload " + unreadable, response.getStatusLine().getStatusCode(), equalTo(422));
            var body = mapper.readValue(EntityUtils.toString(response.getEntity()), Map.class);
            assertThat(body.get("callbackErrors").toString(), containsString("greeting"));
        }
        assertThat(caseDataRevision(), equalTo(revision));
        assertThat(auditCountForCase(caseRef), equalTo(audits));
    }

    @Order(39)
    @Test
    public void externalEventCanMoveTheCaseAndLaterRefuseToStart() throws Exception {
        long reference = createAdditionalCase("TEST_SOLICITOR@mailinator.com");

        var start = startExternalEvent(reference, ExternalGreetingEvent.FAREWELL.id());
        assertThat("an event without a start payload sends none",
            start.getCaseDetails().getData().get("sdkEventPayload"), equalTo(null));
        var response = submitExternalEvent(reference, ExternalGreetingEvent.FAREWELL.id(), start.getToken(),
            mapper.writeValueAsString(new ExternalGreetingEvent.Farewell("all done")));

        assertThat(response.getStatusLine().getStatusCode(), equalTo(201));
        var state = db.queryForObject("select state from ccd.case_data where reference = :ref",
            Map.of("ref", reference), String.class);
        assertThat(state, equalTo(State.Withdrawn.name()));
        assertThat(getLatestAuditEvent(EXTERNAL_EVENT_USER, reference, ExternalGreetingEvent.FAREWELL.id())
            .get("summary"), equalTo("all done"));

        var refused = assertThrows(FeignException.class,
            () -> startExternalEvent(reference, ExternalGreetingEvent.GREETING.id()));
        assertThat(refused.status(), equalTo(422));
        assertThat(refused.contentUTF8(), containsString("The case has been withdrawn"));
    }

    private static final String EXTERNAL_EVENT_USER = "TEST_CASE_WORKER_USER@mailinator.com";

    /** The events EXUI's case view offers the user as next steps. */
    @SneakyThrows
    private List<String> exuiTriggers(long reference) {
        var get = buildRequest(EXTERNAL_EVENT_USER, "http://localhost:4452/internal/cases/" + reference, HttpGet::new);
        withCcdAccept(get, ACCEPT_UI_CASE_VIEW);
        var response = HttpClientBuilder.create().build().execute(get);
        assertThat(response.getStatusLine().getStatusCode(), equalTo(200));
        Map<String, Object> view = mapper.readValue(EntityUtils.toString(response.getEntity()), new TypeReference<>() {});
        return ((List<Map<String, Object>>) view.get("triggers")).stream()
            .map(trigger -> (String) trigger.get("id"))
            .toList();
    }

    private StartEventResponse startExternalEvent(long reference, String eventId) {
        return ccdApi.startEvent(getAuthorisation(EXTERNAL_EVENT_USER), getServiceAuth(),
            String.valueOf(reference), eventId);
    }

    /** Posts only the payload field, as a bespoke frontend does; CCD's UI likewise posts only an event's fields. */
    @SneakyThrows
    private CloseableHttpResponse submitExternalEvent(long reference, String eventId, String token, String payload) {
        var data = new HashMap<String, Object>();
        data.put("sdkEventPayload", payload);
        return HttpClientBuilder.create().build().execute(
            prepareEventRequestWithToken(EXTERNAL_EVENT_USER, eventId, data, token, reference));
    }

    @SneakyThrows
    @Order(60)
    @Test
    void taskListEventKeepsAnswersAcrossPagesAndHoldsSubmissionUntilEverySectionIsDone() {
        String user = "TEST_CASE_WORKER_USER@mailinator.com";
        String eventId = SimpleCaseConfiguration.CLAIM_EVENT;
        long reference = Long.parseLong(
            (String) mapper.readValue(createSimpleCase(user, Map.of("subject", "Task list case")).body(), Map.class)
                .get("id"));

        Map<String, Object> view = taskListView(user, reference);
        assertThat(view.get("aboutYouStatus"), equalTo("AVAILABLE"));
        assertThat(view.get("aboutYouEntryPage"), equalTo("aboutPage"));
        assertThat(view.get("tenancyStatus"), equalTo("NOT_AVAILABLE_YET"));
        assertThat(view.get("checkAndSubmitStatus"), equalTo("NOT_AVAILABLE_YET"));

        // Manage Case sends only the pages visited in its session, so a later page's payload lacks the earlier answers.
        var startEvent = ccdApi.startEvent(getAuthorisation(user), getServiceAuth(), String.valueOf(reference), eventId);
        taskListPage(user, reference, startEvent.getToken(), "aboutPage", Map.of("claimantName", "Ada"));
        taskListPage(user, reference, startEvent.getToken(), "contactPage",
            Map.of("claimantEmail", "ada@example.com"), Map.of("claimantName", "Ada"));

        view = taskListView(user, reference);
        assertThat(view.get("aboutYouStatus"), equalTo("DONE"));
        assertThat(view.get("tenancyStatus"), equalTo("AVAILABLE"));
        assertThat(view.get("checkAndSubmitStatus"), equalTo("NOT_AVAILABLE_YET"));

        var secondSession = ccdApi.startEvent(getAuthorisation(user), getServiceAuth(), String.valueOf(reference),
            eventId);
        var startData = mapper.convertValue(secondSession.getCaseDetails().getData(), SimpleCaseData.class);
        assertThat("saved answers come back when the event starts", startData.getClaimantName(), equalTo("Ada"));

        // The final page is entered in a fresh session, so its payload carries only its own answer.
        var finalPage = taskListPage(user, reference, secondSession.getToken(), "sotPage",
            Map.of("statementOfTruth", "I believe it"));
        assertThat(finalPage.get("claimantName"), equalTo("Ada"));

        var refused = HttpClientBuilder.create().build().execute(prepareEventRequestWithToken(
            user, eventId, Map.of("statementOfTruth", "I believe it"), secondSession.getToken(), reference));
        assertThat(EntityUtils.toString(refused.getEntity()),
            containsString("Complete every section of the task list before submitting"));
        assertThat(refused.getStatusLine().getStatusCode(), equalTo(422));

        var summaryPage = taskListPage(user, reference, secondSession.getToken(), "tenancyPage",
            Map.of("rentAmount", "750"));
        assertThat("the page before the summary page returns the summary of every saved answer",
            (String) summaryPage.get(TASK_LIST_SUMMARY_FIELD), allOf(containsString("About you"),
                containsString("Claimant name"), containsString("Ada"), containsString("ada@example.com"),
                containsString("750")));
        view = taskListView(user, reference);
        assertThat(view.get("tenancyStatus"), equalTo("DONE"));
        // The statement of truth was answered and saved before, so the submit section is Done once the others are.
        assertThat(view.get("checkAndSubmitStatus"), equalTo("DONE"));

        var accepted = HttpClientBuilder.create().build().execute(prepareEventRequestWithToken(
            user, eventId, Map.of("statementOfTruth", "I believe it"), secondSession.getToken(), reference));
        assertThat(EntityUtils.toString(accepted.getEntity()), accepted.getStatusLine().getStatusCode(), equalTo(201));

        var submitted = claims.submitted(reference);
        assertThat(submitted.getClaimantName(), equalTo("Ada"));
        assertThat(submitted.getRentAmount(), equalTo("750"));
        assertThat(submitted.getStatementOfTruth(), equalTo("I believe it"));
    }

    @SneakyThrows
    @Order(61)
    @Test
    void startAgainEmptiesTheSavedAnswersOnlyWhenConfirmedAndLeavesTheCaseState() {
        String user = "TEST_CASE_WORKER_USER@mailinator.com";
        long reference = Long.parseLong(
            (String) mapper.readValue(createSimpleCase(user, Map.of("subject", "Start again case")).body(), Map.class)
                .get("id"));
        var startEvent = ccdApi.startEvent(getAuthorisation(user), getServiceAuth(), String.valueOf(reference),
            SimpleCaseConfiguration.CLAIM_EVENT);
        taskListPage(user, reference, startEvent.getToken(), "aboutPage", Map.of("claimantName", "Ada"));
        assertThat(taskListView(user, reference).get("simpleCaseClaimTaskListStarted"), equalTo("Yes"));
        String stateBefore = ccdApi.getCase(getAuthorisation(user), getServiceAuth(), String.valueOf(reference))
            .getState();

        assertThat("a No changes nothing", startAgain(user, reference, "No"), equalTo(201));
        var kept = ccdApi.startEvent(getAuthorisation(user), getServiceAuth(), String.valueOf(reference),
            SimpleCaseConfiguration.CLAIM_EVENT);
        assertThat(mapper.convertValue(kept.getCaseDetails().getData(), SimpleCaseData.class).getClaimantName(),
            equalTo("Ada"));
        assertThat(taskListView(user, reference).get("aboutYouStatus"), equalTo("IN_PROGRESS"));

        assertThat("a Yes empties the draft", startAgain(user, reference, "Yes"), equalTo(201));
        var emptied = ccdApi.startEvent(getAuthorisation(user), getServiceAuth(), String.valueOf(reference),
            SimpleCaseConfiguration.CLAIM_EVENT);
        assertThat(mapper.convertValue(emptied.getCaseDetails().getData(), SimpleCaseData.class).getClaimantName(),
            nullValue());
        var view = taskListView(user, reference);
        assertThat(view.get("aboutYouStatus"), equalTo("AVAILABLE"));
        assertThat(view.get("simpleCaseClaimTaskListStarted"), equalTo("No"));
        assertThat(view.containsKey(TASK_LIST_SUMMARY_FIELD), equalTo(false));
        assertThat(ccdApi.getCase(getAuthorisation(user), getServiceAuth(), String.valueOf(reference)).getState(),
            equalTo(stateBefore));
    }

    @SneakyThrows
    private int startAgain(String user, long reference, String answer) {
        var token = ccdApi.startEvent(getAuthorisation(user), getServiceAuth(), String.valueOf(reference),
            SimpleCaseConfiguration.CLAIM_START_AGAIN_EVENT).getToken();
        try (var response = HttpClientBuilder.create().build().execute(prepareEventRequestWithToken(user,
            SimpleCaseConfiguration.CLAIM_START_AGAIN_EVENT, Map.of("simpleCaseClaimStartAgainConfirm", answer),
            token, reference))) {
            EntityUtils.consume(response.getEntity());
            return response.getStatusLine().getStatusCode();
        }
    }

    @SneakyThrows
    private Map<String, Object> taskListView(String user, long reference) {
        var viewed = ccdApi.getCase(getAuthorisation(user), getServiceAuth(), String.valueOf(reference));
        return new LinkedHashMap<>(viewed.getData());
    }

    @SneakyThrows
    @SuppressWarnings("unchecked")
    private Map<String, Object> taskListPage(String user, long reference, String token, String page,
                                             Map<String, Object> data) {
        return taskListPage(user, reference, token, page, data, Map.of());
    }

    /**
     * Posts a page as Manage Case does: data holds the current page and event_data every page visited in the session
     * so far. For an existing case CCD merges only event_data over the stored case and ignores data.
     */
    @SneakyThrows
    @SuppressWarnings("unchecked")
    private Map<String, Object> taskListPage(String user, long reference, String token, String page,
                                             Map<String, Object> data, Map<String, Object> earlierPages) {
        String eventId = SimpleCaseConfiguration.CLAIM_EVENT;
        var eventData = new HashMap<String, Object>(earlierPages);
        eventData.putAll(data);
        var validate = buildRequest(user, BASE_URL + "/case-types/" + SimpleCaseConfiguration.CASE_TYPE
            + "/validate?pageId=" + eventId + page, HttpPost::new);
        withCcdAccept(validate, ACCEPT_CASE_DATA_VALIDATE);
        validate.setEntity(new StringEntity(mapper.writeValueAsString(Map.of(
            "data", data,
            "event_data", eventData,
            "event", Map.of("id", eventId),
            "event_token", token,
            "case_reference", String.valueOf(reference),
            "ignore_warning", false
        )), ContentType.APPLICATION_JSON));
        try (var response = HttpClientBuilder.create().build().execute(validate)) {
            var body = EntityUtils.toString(response.getEntity());
            assertThat("validate returned " + body, response.getStatusLine().getStatusCode(), equalTo(200));
            return (Map<String, Object>) mapper.readValue(body, Map.class).get("data");
        }
    }

    @SneakyThrows
    @Order(300)
    @Test
    void cascadingDeleteRemovesAllCaseData() {
        transactionTemplate.executeWithoutResult(status -> {
            db.getJdbcTemplate().queryForObject(
                "select set_config('ccd.audit_disabled', 'true', true)",
                String.class
            );
            db.getJdbcTemplate().execute("DELETE FROM ccd.case_data");
        });

        Integer caseDataCount = db.getJdbcTemplate()
            .queryForObject("SELECT COUNT(*) FROM ccd.case_data", Integer.class);
        assertThat("Case data table should be empty after delete", caseDataCount, equalTo(0));
        Integer auditCount = db.getJdbcTemplate()
            .queryForObject("SELECT COUNT(*) FROM ccd.audit_log", Integer.class);
        assertThat("Audit data should be empty after case deletion", auditCount, equalTo(0));
    }

    private enum OversizedState {
        VALUE;

        @Override
        public String toString() {
            return "s".repeat(256);
        }
    }

}
