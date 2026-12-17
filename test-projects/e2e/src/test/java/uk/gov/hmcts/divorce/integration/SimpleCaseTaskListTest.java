package uk.gov.hmcts.divorce.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import uk.gov.hmcts.ccd.sdk.CCDDefinitionGenerator;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.runtime.TaskListRuntime;
import uk.gov.hmcts.divorce.simplecase.InMemoryTaskListDraftStore;
import uk.gov.hmcts.divorce.simplecase.SimpleCaseConfiguration;
import uk.gov.hmcts.divorce.simplecase.model.SimpleCaseData;

import java.io.File;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@TestPropertySource(properties = {
    "spring.datasource.url=jdbc:tc:postgresql:15-alpine:///e2e",
    "spring.datasource.driverClassName=org.testcontainers.jdbc.ContainerDatabaseDriver",
    "spring.jms.servicebus.enabled=false",
    "spring.autoconfigure.exclude=com.azure.spring.cloud.autoconfigure.implementation.jms.ServiceBusJmsAutoConfiguration"
})
class SimpleCaseTaskListTest {

    private static final long CASE = 1234567890123456L;
    private static final String EVENT = SimpleCaseConfiguration.CLAIM_EVENT;
    private static final String START_AGAIN_EVENT = SimpleCaseConfiguration.CLAIM_START_AGAIN_EVENT;
    private static final String SUMMARY_FIELD = "simpleCaseClaimSummary";
    private static final String START_AGAIN_FIELD = "simpleCaseClaimStartAgainConfirm";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private InMemoryTaskListDraftStore drafts;

    @Autowired
    private CCDDefinitionGenerator generator;

    @Autowired
    private TaskListRuntime runtime;

    @Autowired
    private ResolvedConfigRegistry registry;

    @Test
    void theDefinitionDeclaresTheTaskListTabItsFieldsAndAMidEventOnEveryPage(@TempDir File out) throws Exception {
        generator.generateAllCaseTypesToJSON(out);
        File caseType = new File(out, SimpleCaseConfiguration.CASE_TYPE);

        JsonNode caseFields = mapper.readTree(new File(caseType, "CaseField.json"));
        assertThat(ids(caseFields)).contains("aboutYouStatus", "aboutYouEntryPage", "tenancyStatus",
            "checkAndSubmitEntryPage", "simpleCaseClaimTaskListShown", "taskList_aboutYou_done");

        JsonNode tab = mapper.readTree(new File(caseType, "CaseTypeTab/2_" + SimpleCaseConfiguration.CLAIM_TAB
            + ".json"));
        assertThat(tab.get(0).get("TabLabel").asText()).isEqualTo("Claim");
        assertThat(ids(tab, "CaseFieldID")).contains("aboutYouStatus", "taskList_tenancy_available");

        JsonNode eventFields = mapper.readTree(new File(caseType, "CaseEventToFields/" + EVENT + ".json"));
        for (JsonNode row : eventFields) {
            if (row.has("CallBackURLMidEvent")) {
                assertThat(row.get("CallBackURLMidEvent").asText()).contains("/callbacks/mid-event?page="
                    + row.get("PageID").asText());
            }
        }
        assertThat(eventFields.findValuesAsText("PageID")).doesNotContain((String) null);
        eventFields.findValuesAsText("PageID").stream().distinct().forEach(page ->
            assertThat(eventFields).anySatisfy(row -> assertThat(row.has("CallBackURLMidEvent")
                && row.get("PageID").asText().equals(page)).isTrue()));

        // The tab gives the roles that can run the event read on the fields the task list fills in.
        File[] roles = new File(caseType, "AuthorisationCaseField").listFiles();
        assertThat(roles).anySatisfy(role -> assertThat(Files.readString(role.toPath())).contains("aboutYouStatus"));
    }

    @Test
    void everyPageSavesProgressAndBringsBackTheAnswersOfPagesNotVisited() throws Exception {
        midEvent("aboutPage", Map.of("claimantName", "Ada"));

        JsonNode contactPage = midEvent("contactPage", Map.of("claimantEmail", "ada@example.com"));

        assertThat(contactPage.at("/data/claimantName").asText()).isEqualTo("Ada");
        JsonNode draft = mapper.readTree(drafts.load(CASE, EVENT).orElseThrow());
        assertThat(draft.get("claimantName").asText()).isEqualTo("Ada");
        assertThat(draft.get("claimantEmail").asText()).isEqualTo("ada@example.com");
        assertThat(draft.get("savedPageIds")).extracting(JsonNode::asText).containsExactly("aboutPage", "contactPage");
    }

    @Test
    void aSectionIsDoneOnTheTabOnceItsPagesAreSavedAsCcdSendsThem() throws Exception {
        long reference = CASE + 2;
        drafts.reset(reference, EVENT);
        midEvent(reference, "aboutPage", Map.of("claimantName", "Ada"));
        midEvent(reference, "contactPage", Map.of("claimantEmail", "ada@example.com"));

        var view = runtime.open(SimpleCaseConfiguration.CASE_TYPE, EVENT, reference, "CREATED").orElseThrow()
            .viewValues(mapper.createObjectNode());

        assertThat(view).containsEntry("aboutYouStatus", "DONE").containsEntry("tenancyStatus", "AVAILABLE");
    }

    @Test
    void caseDataThatCarriesTheGeneratedFieldsReadsIntoTheCaseType() {
        var data = Map.of("claimantName", "Ada", "aboutYouStatus", "DONE", "aboutYouEntryPage", "aboutPage",
            "simpleCaseClaimTaskListShown", "Yes");

        var strict = mapper.copy().enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

        var read = strict.convertValue(data, SimpleCaseData.class);

        assertThat(read.getClaimantName()).isEqualTo("Ada");
    }

    @Test
    void startBringsBackTheSavedAnswers() throws Exception {
        drafts.reset(CASE + 1, EVENT);
        midEvent(CASE + 1, "aboutPage", Map.of("claimantName", "Grace"));

        String response = mockMvc.perform(post("/callbacks/about-to-start")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(request(CASE + 1, Map.of()))))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();

        assertThat(mapper.readTree(response).at("/data/claimantName").asText()).isEqualTo("Grace");
    }

    @Test
    void theDefinitionDeclaresTheSummaryPageStartAgainEventAndTabWording(@TempDir File out) throws Exception {
        generator.generateAllCaseTypesToJSON(out);
        File caseType = new File(out, SimpleCaseConfiguration.CASE_TYPE);

        JsonNode caseFields = mapper.readTree(new File(caseType, "CaseField.json"));
        assertThat(ids(caseFields)).contains(SUMMARY_FIELD, START_AGAIN_FIELD, "simpleCaseClaimTaskListStarted",
            "taskList_simpleCaseClaim_introStart", "taskList_simpleCaseClaim_introResume",
            "taskList_simpleCaseClaim_startAgain", "taskList_simpleCaseClaim_cancel");

        JsonNode eventFields = mapper.readTree(new File(caseType, "CaseEventToFields/" + EVENT + ".json"));
        assertThat(eventFields).filteredOn(row -> row.get("PageID").asText().equals(SimpleCaseConfiguration.SUMMARY_PAGE))
            .extracting(row -> row.get("CaseFieldID").asText())
            .contains(SUMMARY_FIELD);

        JsonNode startAgain = mapper.readTree(new File(caseType, "CaseEventToFields/" + START_AGAIN_EVENT + ".json"));
        assertThat(ids(startAgain, "CaseFieldID")).contains(START_AGAIN_FIELD);
        JsonNode events = mapper.readTree(new File(caseType, "CaseEvent/" + START_AGAIN_EVENT + ".json"));
        assertThat(events.get(0).get("EventEnablingCondition").asText()).isEqualTo("[STATE]=\"NEVER_SHOW\"");
        assertThat(events.get(0).get("Name").asText().length()).isLessThanOrEqualTo(30);
    }

    @Test
    void theSummaryIsSetOnThePageBeforeTheSummaryPageAndNotSavedInTheDraft() throws Exception {
        long reference = CASE + 3;
        drafts.reset(reference, EVENT);
        midEvent(reference, "aboutPage", Map.of("claimantName", "Ada <b>"));
        midEvent(reference, "contactPage", Map.of("claimantEmail", "ada@example.com"));

        JsonNode other = midEvent(reference, "contactPage", Map.of("claimantEmail", "ada@example.com"));
        JsonNode summary = midEvent(reference, "tenancyPage", Map.of("rentAmount", "750"));

        assertThat(other.at("/data").has(SUMMARY_FIELD)).isFalse();
        assertThat(summary.at("/data/" + SUMMARY_FIELD).asText())
            .contains("About you", "Claimant name", "Ada &lt;b&gt;", "ada@example.com", "Rent amount")
            .doesNotContain("<b>");
        assertThat(mapper.readTree(drafts.load(reference, EVENT).orElseThrow()).has(SUMMARY_FIELD)).isFalse();
    }

    @Test
    void startSetsTheSummaryFromTheSavedAnswers() throws Exception {
        long reference = CASE + 4;
        drafts.reset(reference, EVENT);
        midEvent(reference, "aboutPage", Map.of("claimantName", "Grace"));

        String response = mockMvc.perform(post("/callbacks/about-to-start")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(request(reference, Map.of()))))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();

        assertThat(mapper.readTree(response).at("/data/" + SUMMARY_FIELD).asText()).contains("Grace");
    }

    @Test
    void theTabShowsTheStartAgainLinkOnlyOnceAnythingIsAnswered() throws Exception {
        long reference = CASE + 5;
        drafts.reset(reference, EVENT);
        var before = runtime.open(SimpleCaseConfiguration.CASE_TYPE, EVENT, reference, "CREATED").orElseThrow();

        assertThat(before.viewValues(mapper.createObjectNode())).containsEntry("simpleCaseClaimTaskListStarted", "No");

        midEvent(reference, "aboutPage", Map.of("claimantName", "Ada"));
        var after = runtime.open(SimpleCaseConfiguration.CASE_TYPE, EVENT, reference, "CREATED").orElseThrow();

        assertThat(after.viewValues(mapper.createObjectNode())).containsEntry("simpleCaseClaimTaskListStarted", "Yes");
    }

    @Test
    void theStartAgainAnswerIsTheOnlyGeneratedFieldItsEventKeeps() {
        var data = Map.of(START_AGAIN_FIELD, "Yes", "aboutYouStatus", "DONE", "claimantName", "Ada");

        assertThat(registry.startAgainEvent(SimpleCaseConfiguration.CASE_TYPE, START_AGAIN_EVENT))
            .hasValueSatisfying(found -> assertThat(found.taskListEventId()).isEqualTo(EVENT));
        assertThat(registry.withoutTaskListFields(SimpleCaseConfiguration.CASE_TYPE, data, java.util.Set.of(START_AGAIN_FIELD)))
            .containsOnlyKeys(START_AGAIN_FIELD, "claimantName");
    }

    private static List<String> ids(JsonNode rows) {
        return ids(rows, "ID");
    }

    private static List<String> ids(JsonNode rows, String key) {
        return rows.findValuesAsText(key);
    }

    private JsonNode midEvent(String page, Map<String, Object> data) throws Exception {
        return midEvent(CASE, page, data);
    }

    private JsonNode midEvent(long caseReference, String page, Map<String, Object> data) throws Exception {
        String body = mockMvc.perform(post("/callbacks/mid-event").param("page", page)
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(request(caseReference, data))))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return mapper.readTree(body);
    }

    private Map<String, Object> request(long caseReference, Map<String, Object> data) {
        Map<String, Object> caseDetails = new LinkedHashMap<>();
        caseDetails.put("id", caseReference);
        caseDetails.put("jurisdiction", SimpleCaseConfiguration.JURISDICTION);
        caseDetails.put("state", "CREATED");
        caseDetails.put("case_type_id", SimpleCaseConfiguration.CASE_TYPE);
        caseDetails.put("case_data", data);
        return Map.of("event_id", EVENT, "case_details", caseDetails, "case_details_before", caseDetails,
            "ignore_warning", false);
    }
}
