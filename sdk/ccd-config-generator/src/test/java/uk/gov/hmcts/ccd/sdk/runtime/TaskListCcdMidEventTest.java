package uk.gov.hmcts.ccd.sdk.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.web.server.ResponseStatusException;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;
import uk.gov.hmcts.ccd.sdk.tasklist.InMemoryDraftStore;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListCase;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListDraftStore;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListFixtures;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListHooks;
import uk.gov.hmcts.reform.ccd.client.model.CallbackRequest;
import uk.gov.hmcts.reform.fpl.enums.State;

/** Drives a task list through the callbacks as CCD sends them, and reads the tab as it is viewed. */
@SuppressWarnings({"unchecked", "rawtypes"})
public class TaskListCcdMidEventTest {

  private static final long CASE = 4242L;
  private static final ObjectMapper MAPPER = new ObjectMapper().registerModule(new JavaTimeModule());

  private final InMemoryDraftStore store = new InMemoryDraftStore();
  private CcdCallbackExecutor executor;
  private TaskListRuntime runtime;

  private void setUp() {
    var builder = TaskListFixtures.newBuilder();
    builder.decentralisedEvent(TaskListFixtures.EVENT, e -> SubmitResponse.<State>defaultResponse())
        .forStates(State.Open).name("Make a claim")
        .taskList(t -> t.tab("nextSteps").submitSection("checkAndSubmit")).fields()
        .section("aboutYou", "About you", s -> s.completedBy("contactPage"))
        .page("aboutPage").mandatory(TaskListCase::getCountry)
        .page("contactPage").optional(TaskListCase::getYourEmail)
        .section("checkAndSubmit", "Check your answers", s -> { })
        .page("sotPage").mandatory(TaskListCase::getStatementOfTruth);
    var registry = new ResolvedConfigRegistry(List.of(builder.build()));
    var beans = new DefaultListableBeanFactory();
    beans.registerSingleton("store", store);
    runtime = new TaskListRuntime(registry, MAPPER, (ObjectProvider) beans.getBeanProvider(TaskListDraftStore.class),
        (ObjectProvider) beans.getBeanProvider(TaskListHooks.class));
    var runtimes = new DefaultListableBeanFactory();
    runtimes.registerSingleton("runtime", runtime);
    executor = new CcdCallbackExecutor(registry, MAPPER, (ObjectProvider) beans.getBeanProvider(Object.class),
        (ObjectProvider) runtimes.getBeanProvider(TaskListRuntime.class));
  }

  /** CCD sends the stored case data with the page's data merged over it, and the stored case before. */
  private void validate(String page, Map<String, Object> pageData) throws Exception {
    Map<String, Object> stored = new HashMap<>();
    stored.put("tags", List.of());
    Map<String, Object> merged = new HashMap<>(stored);
    merged.putAll(pageData);
    merged.put("aboutYouStatus", "AVAILABLE");
    merged.put("aboutYouEntryPage", "aboutPage");
    merged.put("makeClaimTaskListShown", "Yes");
    ObjectNode body = MAPPER.createObjectNode();
    body.put("event_id", TaskListFixtures.EVENT);
    body.put("ignore_warning", false);
    body.set("case_details", details(merged));
    body.set("case_details_before", details(stored));
    executor.midEvent(MAPPER.treeToValue(body, CallbackRequest.class), page);
  }

  private static Map<String, Object> envelope(Map<String, Object> data) {
    Map<String, Object> details = new HashMap<>();
    details.put("id", CASE);
    details.put("jurisdiction", "TLJ");
    details.put("case_type_id", "TL_CASE");
    details.put("state", "Open");
    details.put("case_data", data);
    return details;
  }

  private static JsonNode details(Map<String, Object> data) {
    return MAPPER.valueToTree(envelope(data));
  }

  @Test
  public void aSectionIsDoneOnceItsPagesAreSavedInSeparateRequests() throws Exception {
    setUp();
    validate("aboutPage", Map.of("country", "England"));
    validate("contactPage", Map.of("yourEmail", "ada@example.com"));

    ObjectNode stored = MAPPER.createObjectNode();
    stored.set("tags", MAPPER.createArrayNode());
    Map<String, String> view = runtime.open("TL_CASE", TaskListFixtures.EVENT, CASE, "Open").orElseThrow()
        .viewValues(stored);

    assertThat(view).containsEntry("aboutYouStatus", "DONE");
  }

  @Test
  public void answersPostedOnlyInDataNeverReachTheCallbackSoTheSectionStaysInProgress() throws Exception {
    setUp();
    validate("aboutPage", Map.of());
    validate("contactPage", Map.of());

    ObjectNode stored = MAPPER.createObjectNode();
    stored.set("tags", MAPPER.createArrayNode());
    Map<String, String> view = runtime.open("TL_CASE", TaskListFixtures.EVENT, CASE, "Open").orElseThrow()
        .viewValues(stored);

    assertThat(view).containsEntry("aboutYouStatus", "IN_PROGRESS");
  }

  private Map<String, String> view() {
    ObjectNode stored = MAPPER.createObjectNode();
    stored.set("tags", MAPPER.createArrayNode());
    return runtime.open("TL_CASE", TaskListFixtures.EVENT, CASE, "Open").orElseThrow().viewValues(stored);
  }

  @Test
  public void theSubmitSectionAnsweredFirstIsDoneAsSoonAsEveryOtherSectionIs() throws Exception {
    setUp();
    validate("sotPage", Map.of("statementOfTruth", "I believe it"));
    assertThat(view()).containsEntry("checkAndSubmitStatus", "NOT_AVAILABLE_YET");

    validate("aboutPage", Map.of("country", "England"));
    validate("contactPage", Map.of("yourEmail", "ada@example.com"));

    assertThat(view()).containsEntry("aboutYouStatus", "DONE").containsEntry("checkAndSubmitStatus", "DONE");
  }

  @Test
  public void aPageTheEventDoesNotHaveIsNotFoundAndIsNotRecorded() throws Exception {
    setUp();
    validate("aboutPage", Map.of("country", "England"));

    assertThatThrownBy(() -> validate("noSuchPage", Map.of("country", "England")))
        .isInstanceOf(ResponseStatusException.class).hasMessageContaining("Handler not found");

    assertThat(store.draft(CASE, TaskListFixtures.EVENT).path("savedPageIds")).hasSize(1);
  }
}
