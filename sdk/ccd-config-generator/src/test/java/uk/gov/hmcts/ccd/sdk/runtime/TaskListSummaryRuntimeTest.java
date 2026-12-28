package uk.gov.hmcts.ccd.sdk.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.api.callback.AboutToStartOrSubmitResponse;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;
import uk.gov.hmcts.ccd.sdk.tasklist.InMemoryDraftStore;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListCase;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListDraftStore;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListFixtures;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListHooks;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListTab;
import uk.gov.hmcts.reform.ccd.client.model.CallbackRequest;
import uk.gov.hmcts.reform.fpl.enums.State;

/** The summary page's field is filled at start and on the page before it, and never reaches the draft. */
@SuppressWarnings({"unchecked", "rawtypes"})
public class TaskListSummaryRuntimeTest {

  private static final long CASE = 909L;
  private static final String SUMMARY = "makeClaimSummary";
  private static final String NOT_READY = "makeClaimSummaryNotReady";
  private static final ObjectMapper MAPPER = new ObjectMapper().registerModule(new JavaTimeModule());

  private final InMemoryDraftStore store = new InMemoryDraftStore();
  private CcdCallbackExecutor executor;
  private TaskListRuntime runtime;
  private boolean formatCountry;
  private boolean useTaskList = true;
  private boolean failFormat;

  /** Writes a country the service's own way. */
  class Hooks implements TaskListHooks<TaskListCase> {
    @Override
    public boolean usesTaskList(long caseReference, String eventId) {
      return useTaskList;
    }

    @Override
    public Optional<String> formatSummaryValue(String fieldId, JsonNode value) {
      if (failFormat) {
        throw new IllegalStateException("cannot format");
      }
      return formatCountry && fieldId.equals("country") ? Optional.of("Country: " + value.asText()) : Optional.empty();
    }
  }

  @Before
  public void setUp() {
    declare(null);
  }

  private void declare(String unavailable) {
    var builder = TaskListFixtures.newBuilder();
    builder.decentralisedEvent(TaskListFixtures.EVENT, e -> SubmitResponse.<State>defaultResponse())
        .forStates(State.Open).name("Make a claim")
        .taskList(t -> {
          t.tab("nextSteps").submitSection("checkAndSubmit")
              .summaryPage("checkAnswers", "Check your answers", "Check before you submit.");
          if (unavailable != null) {
            t.summaryUnavailable(unavailable);
          }
        }).fields()
        .section("aboutYou", "About you", s -> s.completedBy("contactPage"))
        .page("aboutPage").mandatory(TaskListCase::getCountry)
        .readonly(TaskListCase::getDerivedFlag, TaskListTab.NEVER_SHOW, true)
        .optional(TaskListCase::getClaimsRent, "derivedFlag=\"Yes\"")
        .page("contactPage").optional(TaskListCase::getYourEmail)
        .page("notesPage").showCondition("country=\"Wales\"").optional(TaskListCase::getNotes)
        .section("checkAndSubmit", "Check and submit", s -> { })
        .page("sotPage").mandatory(TaskListCase::getStatementOfTruth);
    var registry = new ResolvedConfigRegistry(List.of(builder.build()));
    var beans = new DefaultListableBeanFactory();
    beans.registerSingleton("store", store);
    beans.registerSingleton("hooks", new Hooks());
    runtime = new TaskListRuntime(registry, MAPPER, (ObjectProvider) beans.getBeanProvider(TaskListDraftStore.class),
        (ObjectProvider) beans.getBeanProvider(TaskListHooks.class));
    var runtimes = new DefaultListableBeanFactory();
    runtimes.registerSingleton("runtime", runtime);
    executor = new CcdCallbackExecutor(registry, MAPPER, (ObjectProvider) beans.getBeanProvider(Object.class),
        (ObjectProvider) runtimes.getBeanProvider(TaskListRuntime.class));
  }

  private CallbackRequest request(Map<String, Object> data) throws Exception {
    Map<String, Object> details = new HashMap<>();
    details.put("id", CASE);
    details.put("jurisdiction", "TLJ");
    details.put("case_type_id", "TL_CASE");
    details.put("state", "Open");
    details.put("case_data", data);
    ObjectNode body = MAPPER.createObjectNode();
    body.put("event_id", TaskListFixtures.EVENT);
    body.put("ignore_warning", false);
    body.set("case_details", MAPPER.valueToTree(details));
    body.set("case_details_before", MAPPER.valueToTree(details));
    return MAPPER.treeToValue(body, CallbackRequest.class);
  }

  private JsonNode midEvent(String page, Map<String, Object> pageData) throws Exception {
    Map<String, Object> data = new HashMap<>(pageData);
    data.put("tags", List.of());
    AboutToStartOrSubmitResponse response = executor.midEvent(request(data), page);
    return MAPPER.valueToTree(response.getData());
  }

  @Test
  public void thePageBeforeTheSummaryPageReturnsTheSummaryOfEveryAnswerSoFar() throws Exception {
    midEvent("aboutPage", Map.of("country", "England"));

    JsonNode data = midEvent("contactPage", Map.of("yourEmail", "ada@example.com"));

    String summary = data.get(SUMMARY).asText();
    assertThat(summary).contains("<h2 class=\"govuk-heading-m\">About you</h2>")
        .contains("<dt class=\"govuk-summary-list__key\">Country</dt>")
        .contains("<dd class=\"govuk-summary-list__value\">England</dd>")
        .contains(">ada@example.com</dd>");
    assertThat(data.get("country").asText()).isEqualTo("England");
  }

  @Test
  public void theSummaryReachedByContinueListsAQuestionShownByAValueTheStartGaveAnEarlierPage() throws Exception {
    midEvent("aboutPage", Map.of("country", "England", "derivedFlag", "Yes", "claimsRent", "No"));

    String summary = midEvent("contactPage", Map.of("yourEmail", "ada@example.com")).get(SUMMARY).asText();

    assertThat(summary).contains(">Claims rent</dt>").contains(">ada@example.com</dd>");
  }

  @Test
  public void otherPagesDoNotReturnTheSummary() throws Exception {
    assertThat(midEvent("aboutPage", Map.of("country", "England")).has(SUMMARY)).isFalse();
    assertThat(midEvent("sotPage", Map.of("statementOfTruth", "I believe")).has(SUMMARY)).isFalse();
  }

  @Test
  public void aPageThatMayBeHiddenAlsoPrecedesTheSummaryPage() throws Exception {
    var session = runtime.open("TL_CASE", TaskListFixtures.EVENT, CASE, "Open").orElseThrow();

    assertThat(session.summaryFollows("notesPage")).isTrue();
    assertThat(session.summaryFollows("contactPage")).isTrue();
    assertThat(session.summaryFollows("aboutPage")).isFalse();
    assertThat(session.summaryFollows("sotPage")).isFalse();
    assertThat(session.summaryFollows("checkAnswers")).isFalse();
  }

  @Test
  public void aHiddenPageIsLeftOutOfTheSummary() throws Exception {
    midEvent("aboutPage", Map.of("country", "England"));
    midEvent("notesPage", Map.of("notes", "Left over from Wales"));

    String summary = midEvent("contactPage", Map.of("yourEmail", "ada@example.com")).get(SUMMARY).asText();

    assertThat(summary).doesNotContain("Left over from Wales").contains("England");
  }

  @Test
  public void theSummaryIsNeverSavedInTheDraftEvenWhenCcdSendsItBack() throws Exception {
    midEvent("aboutPage", Map.of("country", "England"));
    midEvent("contactPage", Map.of("yourEmail", "ada@example.com"));

    midEvent("sotPage", Map.of("statementOfTruth", "I believe", SUMMARY, "<p>stale</p>"));

    JsonNode draft = store.draft(CASE, TaskListFixtures.EVENT);
    assertThat(draft.has(SUMMARY)).isFalse();
    assertThat(draft.has("makeClaimTaskListShown")).isFalse();
    assertThat(draft.get("statementOfTruth").asText()).isEqualTo("I believe");
  }

  @Test
  public void theSummaryIsSetWhenTheEventStartsFromTheSavedAnswers() throws Exception {
    midEvent("aboutPage", Map.of("country", "England"));
    midEvent("contactPage", Map.of("yourEmail", "ada@example.com"));

    AboutToStartOrSubmitResponse response = executor.aboutToStart(request(Map.of("tags", List.of())), "token", null);

    JsonNode data = MAPPER.valueToTree(response.getData());
    assertThat(data.get(SUMMARY).asText()).contains("England");
    assertThat(data.get("country").asText()).isEqualTo("England");
  }

  @Test
  public void aStartCallbackReturningNoDataStillGetsTheSummaryOnTheCaseAsItIs() throws Exception {
    var builder = TaskListFixtures.newBuilder();
    builder.decentralisedEvent(TaskListFixtures.EVENT, e -> SubmitResponse.<State>defaultResponse())
        .forStates(State.Open).name("Make a claim")
        .aboutToStartCallback(details -> AboutToStartOrSubmitResponse.<TaskListCase, State>builder().build())
        .taskList(t -> t.tab("nextSteps").submitSection("a").summaryPage("check", "Check", "Check.")).fields()
        .section("a", "About you", s -> { })
        .page("aboutPage").mandatory(TaskListCase::getCountry)
        .page("check2").optional(TaskListCase::getYourEmail);
    var registry = new ResolvedConfigRegistry(List.of(builder.build()));
    var beans = new DefaultListableBeanFactory();
    beans.registerSingleton("store", store);
    var tl = new TaskListRuntime(registry, MAPPER, (ObjectProvider) beans.getBeanProvider(TaskListDraftStore.class),
        (ObjectProvider) beans.getBeanProvider(TaskListHooks.class));
    var runtimes = new DefaultListableBeanFactory();
    runtimes.registerSingleton("runtime", tl);
    var withCallback = new CcdCallbackExecutor(registry, MAPPER, (ObjectProvider) beans.getBeanProvider(Object.class),
        (ObjectProvider) runtimes.getBeanProvider(TaskListRuntime.class));

    var response = withCallback.aboutToStart(request(Map.of("country", "England", "tags", List.of())), "t", null);

    JsonNode data = MAPPER.valueToTree(response.getData());
    assertThat(data.get(SUMMARY).asText()).contains("England");
    assertThat(data.get("country").asText()).isEqualTo("England");
  }

  @Test
  public void continuingWhileTheSummarySectionIsNotAvailableShowsThePageThatLinksBackToTheTaskList() throws Exception {
    JsonNode data = midEvent("contactPage", Map.of("yourEmail", "ada@example.com"));

    assertThat(data.get(SUMMARY).asText()).isEmpty();
    assertThat(data.get(NOT_READY).asText())
        .contains("before you can start “Check and submit”")
        .contains("<a class=\"govuk-link\" href=\"../../../909#Next%20steps\">Return to the task list</a>");
  }

  @Test
  public void theLinkBackToTheTaskListLoadsTheCaseAgainFromEitherFormOfTheEventPageAddress() throws Exception {
    JsonNode data = midEvent("contactPage", Map.of("yourEmail", "ada@example.com"));
    Matcher link = Pattern.compile("href=\"([^\"]+)\"").matcher(data.get(NOT_READY).asText());
    assertThat(link.find()).isTrue();
    String href = link.group(1);

    // Manage Case routes a link that starts with / inside the app, where it shows the case as it was when the
    // event started
    assertThat(href).doesNotStartWith("/");
    URI longForm = URI.create("https://mc/cases/case-details/TLJ/TL_CASE/909/trigger/makeClaim/makeClaimcheckNotReady");
    URI shortForm = URI.create("https://mc/cases/case-details/909/trigger/makeClaim/makeClaimcheckNotReady?tid=1");
    assertThat(longForm.resolve(href)).hasToString("https://mc/cases/case-details/TLJ/TL_CASE/909#Next%20steps");
    assertThat(shortForm.resolve(href)).hasToString("https://mc/cases/case-details/909#Next%20steps");
  }

  @Test
  public void thePageInPlaceOfTheSummaryCannotBeContinuedFrom() throws Exception {
    midEvent("contactPage", Map.of("yourEmail", "ada@example.com"));

    AboutToStartOrSubmitResponse response =
        executor.midEvent(request(Map.of("tags", List.of())), "checkAnswersNotReady");

    assertThat(response.getErrors()).containsExactly("Complete every section of the task list before submitting");
  }

  @Test
  public void oncePreviousSectionsAreDoneTheSummaryIsShownAndThePageInItsPlaceIsNot() throws Exception {
    midEvent("aboutPage", Map.of("country", "England"));

    JsonNode data = midEvent("contactPage", Map.of("yourEmail", "ada@example.com"));

    assertThat(data.get(SUMMARY).asText()).contains("England");
    assertThat(data.get(NOT_READY).asText()).isEmpty();
  }

  @Test
  public void theSummaryIsEmptyAtStartWhenNothingIsAnswered() throws Exception {
    AboutToStartOrSubmitResponse response = executor.aboutToStart(request(Map.of("tags", List.of())), "token", null);

    JsonNode data = MAPPER.valueToTree(response.getData());
    assertThat(data.get(SUMMARY).asText()).isEmpty();
    assertThat(data.get(NOT_READY).asText()).contains("Return to the task list");
  }

  @Test
  public void theSubmitSectionIsEnteredAtTheSummaryPageWhichIsNeverCountedHidden() throws Exception {
    var session = runtime.open("TL_CASE", TaskListFixtures.EVENT, CASE, "Open").orElseThrow();

    assertThat(session.viewValues(MAPPER.createObjectNode())).containsEntry("checkAndSubmitEntryPage", "checkAnswers");
  }

  @Test
  public void noSummaryIsSetWhenTheServiceTurnsTheTaskListOff() throws Exception {
    useTaskList = false;

    AboutToStartOrSubmitResponse start = executor.aboutToStart(request(Map.of("tags", List.of())), "token", null);
    JsonNode page = midEvent("contactPage", Map.of("yourEmail", "ada@example.com"));

    assertThat(MAPPER.valueToTree(start.getData()).has(SUMMARY)).isFalse();
    assertThat(page.has(SUMMARY)).isFalse();
  }

  @Test
  public void aSummaryThatCannotBeBuiltIsEmptyWhenNoUnavailableTextIsDeclared() throws Exception {
    String earlier = summaryBuiltOnAnEarlierContinue();
    failFormat = true;

    JsonNode page = midEvent("contactPage", Map.of("yourEmail", "ada@example.com", SUMMARY, earlier));

    assertThat(page.get(SUMMARY).asText()).isEmpty();
  }

  @Test
  public void aSummaryThatCannotBeBuiltShowsTheUnavailableTextWhenDeclared() throws Exception {
    declare("<p>Your answers cannot be shown.</p>");
    String earlier = summaryBuiltOnAnEarlierContinue();
    failFormat = true;

    JsonNode page = midEvent("contactPage", Map.of("yourEmail", "ada@example.com", SUMMARY, earlier));

    assertThat(page.get(SUMMARY).asText()).isEqualTo("<p>Your answers cannot be shown.</p>");
  }

  private String summaryBuiltOnAnEarlierContinue() throws Exception {
    midEvent("aboutPage", Map.of("country", "England"));
    String summary = midEvent("contactPage", Map.of("yourEmail", "ada@example.com")).get(SUMMARY).asText();
    assertThat(summary).contains("England");
    return summary;
  }

  @Test
  public void theRuntimeSaysWhetherTheTaskListIsUsedForTheCurrentUser() {
    assertThat(runtime.usesTaskList("TL_CASE", TaskListFixtures.EVENT, CASE)).isTrue();
    useTaskList = false;
    assertThat(runtime.usesTaskList("TL_CASE", TaskListFixtures.EVENT, CASE)).isFalse();
  }

  @Test
  public void theServiceCanFormatAnAnswer() throws Exception {
    formatCountry = true;
    midEvent("aboutPage", Map.of("country", "England"));

    String summary = midEvent("contactPage", Map.of("yourEmail", "ada@example.com")).get(SUMMARY).asText();

    assertThat(summary).contains(">Country: England</dd>");
  }
}
