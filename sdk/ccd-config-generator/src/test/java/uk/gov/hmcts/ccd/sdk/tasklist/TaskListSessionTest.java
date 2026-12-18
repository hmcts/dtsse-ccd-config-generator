package uk.gov.hmcts.ccd.sdk.tasklist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.collect.ImmutableSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import uk.gov.hmcts.ccd.sdk.ConfigBuilderImpl;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.api.CCD;
import uk.gov.hmcts.ccd.sdk.api.Event;
import uk.gov.hmcts.ccd.sdk.api.FieldCollection;
import uk.gov.hmcts.ccd.sdk.api.Permission;
import uk.gov.hmcts.ccd.sdk.api.CaseDetails;
import uk.gov.hmcts.ccd.sdk.api.callback.AboutToStartOrSubmitResponse;
import uk.gov.hmcts.ccd.sdk.api.callback.MidEvent;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;
import uk.gov.hmcts.ccd.sdk.runtime.TaskListRuntime;
import uk.gov.hmcts.ccd.sdk.runtime.TaskListSession;
import uk.gov.hmcts.reform.fpl.enums.State;
import uk.gov.hmcts.reform.fpl.enums.UserRole;

@SuppressWarnings({"unchecked", "rawtypes"})
public class TaskListSessionTest {

  private static final long CASE = 1234L;
  private static final ObjectMapper MAPPER = new ObjectMapper();

  private final InMemoryDraftStore store = new InMemoryDraftStore();
  private final ConditionalHooks hooks = new ConditionalHooks();
  private TaskListSession session;
  private TaskListRuntime runtime;

  /** Routing the service works out from answers, and a decision of whether to use the task list. */
  static class ConditionalHooks implements TaskListHooks<TaskListCase> {
    boolean use = true;
    boolean completes = true;
    boolean submitWithoutDraft = false;

    @Override
    public boolean usesTaskList(long caseReference, String eventId) {
      return use;
    }

    @Override
    public void deriveRouting(TaskListCase data) {
      data.setDerivedFlag(data.getCountry() == null ? null : "for-" + data.getCountry());
    }

    @Override
    public Set<String> ignoredDraftKeys(JsonNode draft) {
      return Set.of("ignoredKey");
    }

    @Override
    public boolean completesEvent(TaskListCase data) {
      return completes;
    }

    @Override
    public boolean submitWithoutDraftAllowed(TaskListCase data) {
      return submitWithoutDraft;
    }
  }

  @Before
  public void setUp() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.threeSections(builder);
    var registry = new ResolvedConfigRegistry(List.of(builder.build()));
    var beans = new DefaultListableBeanFactory();
    beans.registerSingleton("store", store);
    beans.registerSingleton("hooks", hooks);
    runtime = new TaskListRuntime(registry, MAPPER, (ObjectProvider) beans.getBeanProvider(TaskListDraftStore.class),
        (ObjectProvider) beans.getBeanProvider(TaskListHooks.class));
    session = runtime.open("TL_CASE", TaskListFixtures.EVENT, CASE, "Open").orElseThrow();
  }

  private static TaskListCase data(String country, String name) {
    return TaskListCase.builder().country(country).yourName(name).build();
  }

  private AboutToStartOrSubmitResponse<TaskListCase, State> midEvent(String page, TaskListCase answers,
                                                                   MidEvent<TaskListCase, State> handler) {
    var details = new CaseDetails<TaskListCase, State>();
    details.setId(CASE);
    details.setData(answers);
    return session.midEvent(page, details, details, handler);
  }

  private AboutToStartOrSubmitResponse<TaskListCase, State> save(String page, TaskListCase answers) {
    return midEvent(page, answers, null);
  }

  private Set<String> savedPages() {
    Set<String> pages = new java.util.TreeSet<>();
    store.draft(CASE, TaskListFixtures.EVENT).path("savedPageIds").forEach(page -> pages.add(page.asText()));
    return pages;
  }

  @Test
  public void aMidEventSavesTheAnswersAndRecordsThePage() {
    save("aboutPage", data("England", null));

    JsonNode draft = store.draft(CASE, TaskListFixtures.EVENT);
    assertThat(draft.get("country").asText()).isEqualTo("England");
    assertThat(savedPages()).containsExactly("aboutPage");
  }

  @Test
  public void aMidEventBringsBackAnswersOfPagesNotVisitedInTheSession() {
    save("aboutPage", data("England", null));

    var response = save("contactDetails", data(null, "Ada"));

    assertThat(response.getData().getCountry()).isEqualTo("England");
    assertThat(response.getData().getYourName()).isEqualTo("Ada");
    assertThat(store.draft(CASE, TaskListFixtures.EVENT).get("country").asText()).isEqualTo("England");
    assertThat(savedPages()).containsExactly("aboutPage", "contactDetails");
  }

  @Test
  public void thePayloadWinsOverTheDraftForTheCurrentPage() {
    save("aboutPage", data("England", null));

    var response = save("aboutPage", data("Wales", null));

    assertThat(response.getData().getCountry()).isEqualTo("Wales");
    assertThat(store.draft(CASE, TaskListFixtures.EVENT).get("country").asText()).isEqualTo("Wales");
  }

  @Test
  public void anAnswerTheUserEmptiedIsRemovedFromTheDraft() {
    save("contactDetails", data(null, "Ada"));

    var emptied = data(null, null);
    var response = save("contactDetails", emptied);

    assertThat(response.getData().getYourName()).isNull();
    assertThat(store.draft(CASE, TaskListFixtures.EVENT).has("yourName")).isFalse();
  }

  @Test
  public void aPageHandlerSeesTheMergedAnswersAndWhatItSetsOnTheEventIsSaved() {
    save("aboutPage", data("England", null));
    List<String> seen = new java.util.ArrayList<>();

    midEvent("contactDetails", data(null, "Ada"), (details, before) -> {
      seen.add(details.getData().getCountry());
      details.getData().setNotes("from the handler");
      return AboutToStartOrSubmitResponse.<TaskListCase, State>builder().data(details.getData()).build();
    });

    assertThat(seen).containsExactly("England");
    assertThat(store.draft(CASE, TaskListFixtures.EVENT).get("notes").asText()).isEqualTo("from the handler");
    assertThat(store.draft(CASE, TaskListFixtures.EVENT).has("derivedFlag")).isFalse();
  }

  @Test
  public void aRejectedPageSavesItsAnswersButIsNotRecorded() {
    var response = midEvent("aboutPage", data("England", null), (details, before) ->
        AboutToStartOrSubmitResponse.<TaskListCase, State>builder().data(details.getData())
            .errors(List.of("Not right")).build());

    assertThat(response.getErrors()).containsExactly("Not right");
    assertThat(store.draft(CASE, TaskListFixtures.EVENT).get("country").asText()).isEqualTo("England");
    assertThat(savedPages()).isEmpty();
  }


  @Test
  public void aRejectedPageStillRemovesTheAnswersTheUserClearedOnIt() {
    save("aboutPage", data("England", null));
    save("rentPage", TaskListCase.builder().rentDue("100").build());

    midEvent("aboutPage", data(null, null), (details, before) ->
        AboutToStartOrSubmitResponse.<TaskListCase, State>builder().data(details.getData())
            .errors(List.of("No")).build());

    JsonNode draft = store.draft(CASE, TaskListFixtures.EVENT);
    assertThat(draft.has("country")).isFalse();
    assertThat(draft.get("rentDue").asText()).isEqualTo("100");
    assertThat(savedPages()).doesNotContain("aboutPage").contains("rentPage");
  }

  @Test
  public void aPageReturningWarningsIsRecorded() {
    midEvent("aboutPage", data("England", null), (details, before) ->
        AboutToStartOrSubmitResponse.<TaskListCase, State>builder().data(details.getData())
            .warnings(List.of("Are you sure?")).build());

    assertThat(store.draft(CASE, TaskListFixtures.EVENT).get("country").asText()).isEqualTo("England");
    assertThat(savedPages()).containsExactly("aboutPage");
  }

  @Test
  public void aPageReturningNoWarningsIsRecorded() {
    midEvent("aboutPage", data("England", null), (details, before) ->
        AboutToStartOrSubmitResponse.<TaskListCase, State>builder().data(details.getData()).build());

    assertThat(savedPages()).containsExactly("aboutPage");
  }

  @Test
  public void aRejectedPageWithdrawsItsSectionsCompletion() {
    save("aboutPage", data("England", null));
    save("contactDetails", data(null, "Ada"));
    assertThat(savedPages()).contains("contactDetails");

    midEvent("aboutPage", data("England", null), (details, before) ->
        AboutToStartOrSubmitResponse.<TaskListCase, State>builder().errors(List.of("No")).build());

    assertThat(savedPages()).doesNotContain("aboutPage", "contactDetails");
  }

  @Test
  public void changingAnAnswerWithdrawsConfirmationOfItsOwnSectionOnly() {
    save("aboutPage", data("England", null));
    save("contactDetails", data(null, "Ada"));
    save("rentPage", TaskListCase.builder().rentDue("100").build());
    save("notesPage", new TaskListCase());
    assertThat(savedPages()).contains("contactDetails", "notesPage");

    save("aboutPage", data("Wales", null));

    assertThat(savedPages()).contains("aboutPage", "notesPage").doesNotContain("contactDetails");
  }

  @Test
  public void aCallbackThatClearsAnAnswerOfAnotherPageRemovesItAndUnsavesThatPage() {
    save("aboutPage", data("England", null));
    save("contactDetails", data(null, "Ada"));

    midEvent("aboutPage", data("England", null), (details, before) -> {
      details.getData().setYourName(null);
      return AboutToStartOrSubmitResponse.<TaskListCase, State>builder().data(details.getData()).build();
    });

    assertThat(store.draft(CASE, TaskListFixtures.EVENT).has("yourName")).isFalse();
    assertThat(savedPages()).containsExactly("aboutPage");
  }

  @Test
  public void aPageWithoutAHandlerStillSaves() {
    var response = save("sotPage", TaskListCase.builder().statementOfTruth("Yes").build());

    assertThat(response.getData().getStatementOfTruth()).isEqualTo("Yes");
    assertThat(savedPages()).containsExactly("sotPage");
  }

  @Test
  public void aValueMergedFromTheDraftAndLeftAloneIsNotWrittenBack() {
    save("aboutPage", data("England", null));
    int writes = store.patches;
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"England","yourName":"Colleague","savedPageIds":["aboutPage"]}""");

    save("contactDetails", data(null, null));

    assertThat(store.patches).isGreaterThan(writes);
    assertThat(store.draft(CASE, TaskListFixtures.EVENT).has("yourName")).isFalse();
  }

  @Test
  public void keysTheServiceIgnoresAreNotBroughtBack() {
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"England","ignoredKey":"x","savedPageIds":["aboutPage"]}""");

    var merged = (TaskListCase) session.mergeSavedAnswers(new TaskListCase(), "contactDetails");

    assertThat(merged.getCountry()).isEqualTo("England");
    assertThat(MAPPER.valueToTree(merged).has("ignoredKey")).isFalse();
  }

  @Test
  public void aHiddenPagesAnswersAreLeftOutOfWhatIsSubmitted() {
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"Wales","notes":"for a page that is hidden in Wales","yourName":"Ada",
         "savedPageIds":["aboutPage","contactDetails"]}""");

    var forMidEvent = (TaskListCase) session.mergeSavedAnswers(new TaskListCase(), "sotPage");
    var forSubmit = (TaskListCase) session.mergeForSubmit(new TaskListCase());

    assertThat(forMidEvent.getYourName()).isEqualTo("Ada");
    assertThat(forSubmit.getYourName()).isEqualTo("Ada");
    assertThat(forSubmit.getNotes()).isNull();
  }

  @Test
  public void aHiddenPagesStoredAnswersInThePayloadAreLeftOutOfWhatIsSubmitted() {
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"Wales","yourName":"Ada","savedPageIds":["aboutPage","contactDetails"]}""");
    var storedCase = data("Wales", "Ada");
    storedCase.setNotes("saved earlier, before the country made the page hidden");

    var forSubmit = (TaskListCase) session.mergeForSubmit(storedCase);

    assertThat(forSubmit.getYourName()).isEqualTo("Ada");
    assertThat(forSubmit.getNotes()).isNull();
  }

  private TaskListSession readOnlyKeySession() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")).fields()
        .section("one", "One", s -> { }).page("pageOne").mandatory(TaskListCase::getCountry)
        .readonly(TaskListCase::getNotes);
    var registry = new ResolvedConfigRegistry(List.of(builder.build()));
    var beans = new DefaultListableBeanFactory();
    beans.registerSingleton("store", store);
    beans.registerSingleton("hooks", hooks);
    return new TaskListRuntime(registry, MAPPER, (ObjectProvider) beans.getBeanProvider(TaskListDraftStore.class),
        (ObjectProvider) beans.getBeanProvider(TaskListHooks.class))
        .open("TL_CASE", TaskListFixtures.EVENT, CASE, "Open").orElseThrow();
  }

  @Test
  public void aStoredValueOfAReadOnlyKeyBeatsTheDraftsStaleOne() {
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"England","notes":"written by a callback earlier","savedPageIds":["pageOne"]}""");
    var stored = data("England", null);
    stored.setNotes("updated by another event since");

    var started = (TaskListCase) readOnlyKeySession().mergeSavedAnswers(stored, null);

    assertThat(started.getNotes()).isEqualTo("updated by another event since");
  }

  @Test
  public void aReadOnlyKeyTheStoredCaseLacksComesFromTheDraft() {
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"England","notes":"written by a callback earlier","savedPageIds":["pageOne"]}""");

    var started = (TaskListCase) readOnlyKeySession().mergeSavedAnswers(data("England", null), null);

    assertThat(started.getNotes()).isEqualTo("written by a callback earlier");
  }

  @Test
  public void aListAnsweredOnAnEarlierPageSurvivesADeepLinkWhoseTypedPayloadDefaultsItToEmpty() {
    save("aboutPage", TaskListCase.builder().country("England").tags(List.of("a", "b")).build());

    var payload = data(null, "Ada");
    assertThat(payload.getTags()).isEmpty();
    var response = save("contactDetails", payload);

    assertThat(response.getData().getTags()).containsExactly("a", "b");
    assertThat(store.draft(CASE, TaskListFixtures.EVENT).get("tags")).hasSize(2);
    var submitted = (TaskListCase) session.mergeForSubmit(new TaskListCase());
    assertThat(submitted.getTags()).containsExactly("a", "b");
    assertThat(store.draft(CASE, TaskListFixtures.EVENT).get("tags")).hasSize(2);
  }

  @Test
  public void theUserEmptyingAListOnItsOwnPageStillClearsIt() {
    save("aboutPage", TaskListCase.builder().country("England").tags(List.of("a")).build());

    var response = save("aboutPage", data("England", null));

    assertThat(response.getData().getTags()).isEmpty();
    assertThat(store.draft(CASE, TaskListFixtures.EVENT).has("tags")).isFalse();
  }

  @Test
  public void aFirstSaveWithAFullCasePayloadWritesOnlyTheKeysOfTheEvent() {
    var payload = TaskListCase.builder().country("England").notes("n").derivedFlag("outside the event")
        .tags(List.of()).build();

    save("aboutPage", payload);

    var keys = new java.util.TreeSet<String>();
    store.draft(CASE, TaskListFixtures.EVENT).fieldNames().forEachRemaining(keys::add);
    assertThat(keys).containsExactly("country", "notes", "savedPageIds");
  }

  @Test
  public void aSubmissionReadsTheDraftOnce() {
    save("aboutPage", data("England", null));
    store.loads = 0;

    var answers = (TaskListCase) session.mergeForSubmit(new TaskListCase());
    session.incompleteErrors(answers);

    assertThat(store.loads).isEqualTo(1);
  }

  @Test
  public void aSubmissionWithNoDraftIsHeldToTheTaskList() {
    assertThat(session.incompleteErrors(new TaskListCase()))
        .containsExactly(TaskListBuilder.DEFAULT_INCOMPLETE_MESSAGE);
  }

  @Test
  public void aSubmissionAfterTheDraftWasResetIsHeldToTheTaskList() {
    save("aboutPage", data("England", null));
    session.discardDraft();

    assertThat(runtime.open("TL_CASE", TaskListFixtures.EVENT, CASE, "Open").orElseThrow()
        .incompleteErrors(new TaskListCase())).containsExactly(TaskListBuilder.DEFAULT_INCOMPLETE_MESSAGE);
  }

  @Test
  public void aSubmissionWithNoDraftIsLetThroughWhenTheServiceAllowsIt() {
    hooks.submitWithoutDraft = true;

    assertThat(session.incompleteErrors(new TaskListCase())).isEmpty();
  }

  @Test
  public void aSubmissionIsRefusedUntilEverySectionIsDone() {
    save("aboutPage", TaskListCase.builder().country("England").claimsRent("Yes").build());
    save("defendantPage", TaskListCase.builder().defendant(TaskListCase.Person.builder().firstName("Bob")
        .contact(TaskListCase.Contact.builder().phone("1").build()).build()).build());
    save("contactDetails", data(null, "Ada"));

    var answers = (TaskListCase) session.mergeForSubmit(new TaskListCase());

    assertThat(session.incompleteErrors(answers)).containsExactly(TaskListBuilder.DEFAULT_INCOMPLETE_MESSAGE);
  }

  @Test
  public void aSubmissionIsAllowedOnceEverySectionIsDone() {
    save("aboutPage", TaskListCase.builder().country("England").claimsRent("Yes").build());
    save("defendantPage", TaskListCase.builder().defendant(TaskListCase.Person.builder().firstName("Bob")
        .contact(TaskListCase.Contact.builder().phone("1").build()).build()).build());
    save("contactDetails", data(null, "Ada"));
    save("rentPage", TaskListCase.builder().rentDue("100").build());
    save("notesPage", new TaskListCase());

    var answers = (TaskListCase) session.mergeForSubmit(new TaskListCase());

    assertThat(session.incompleteErrors(answers)).isEmpty();
  }

  @Test
  public void anEventThatIsNotCompletedByTheSubmissionIsNotHeldToTheTaskList() {
    hooks.completes = false;

    assertThat(session.completesEvent(new TaskListCase())).isFalse();
  }

  @Test
  public void aSessionIsNotOpenedWhenTheServiceSaysNotToUseTheTaskList() {
    hooks.use = false;

    assertThat(runtime.open("TL_CASE", TaskListFixtures.EVENT, CASE, "Open")).isEmpty();
    assertThat(runtime.open("TL_CASE", "unknownEvent", CASE, "Open")).isEmpty();
  }

  @Test
  public void aDraftWithAnswersButNoSavedPagesIsADraftWithNoProgress() {
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"England","claimsRent":"No","yourName":"Ada"}""");

    save("sotPage", TaskListCase.builder().statementOfTruth("Yes").build());

    assertThat(savedPages()).containsExactly("sotPage");
    assertThat(session.incompleteErrors(new TaskListCase())).isNotEmpty();
  }

  @Test
  public void viewValuesReportProgressFromTheDraft() {
    save("aboutPage", data("England", null));

    Map<String, String> values = session.viewValues(MAPPER.createObjectNode());

    assertThat(values).containsEntry("makeClaimTaskListShown", "Yes")
        .containsEntry("aboutYouStatus", "IN_PROGRESS")
        .containsEntry("aboutYouEntryPage", "defendantPage")
        .containsEntry("checkAndSubmitStatus", "NOT_AVAILABLE_YET");
  }

  @Test
  public void viewValuesWithoutADraftMakeTheFirstSectionAvailable() {
    Map<String, String> values = session.viewValues(MAPPER.createObjectNode());

    assertThat(values).containsEntry("aboutYouStatus", "AVAILABLE").doesNotContainKey("rentStatus");
  }

  @Test
  public void aSectionThatAppliesOnlyWhenAnAnswerSaysSoIsOffTheListUntilThen() {
    Map<String, String> without = session.viewValues(MAPPER.createObjectNode());
    save("aboutPage", TaskListCase.builder().country("England").claimsRent("Yes").build());
    Map<String, String> with = session.viewValues(MAPPER.createObjectNode());

    assertThat(without).doesNotContainKey("rentStatus");
    assertThat(with).containsKey("rentStatus");
    save("aboutPage", TaskListCase.builder().country("England").claimsRent("No").build());
    assertThat(session.viewValues(MAPPER.createObjectNode())).doesNotContainKey("rentStatus");
  }

  @Test
  public void aNestedCompleteKeepsMembersTheServiceWorksOutWhileTheUserAnswersReplace() {
    var saved = TaskListCase.Person.builder().firstName("Bob").derivedName("BOB")
        .contact(TaskListCase.Contact.builder().phone("1").derivedPhone("+441").build()).build();
    store.put(CASE, TaskListFixtures.EVENT, MAPPER.valueToTree(Map.of("defendant", saved,
        "savedPageIds", List.of("defendantPage"))).toString());

    var payload = TaskListCase.builder().defendant(TaskListCase.Person.builder().firstName("Rob")
        .contact(TaskListCase.Contact.builder().phone(null).build()).build()).build();
    var response = save("defendantPage", payload);

    var defendant = response.getData().getDefendant();
    assertThat(defendant.getFirstName()).isEqualTo("Rob");
    assertThat(defendant.getDerivedName()).isEqualTo("BOB");
    assertThat(defendant.getContact().getPhone()).isNull();
    assertThat(defendant.getContact().getDerivedPhone()).isEqualTo("+441");
    JsonNode stored = store.draft(CASE, TaskListFixtures.EVENT).get("defendant");
    assertThat(stored.path("firstName").asText()).isEqualTo("Rob");
    assertThat(stored.path("derivedName").asText()).isEqualTo("BOB");
    assertThat(stored.path("contact").has("phone")).isFalse();
    assertThat(stored.path("contact").path("derivedPhone").asText()).isEqualTo("+441");
  }

  private TaskListCase submittedInState(String state) {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")).fields()
        .section("only", "Only", section -> { })
        .page("first").mandatory(TaskListCase::getCountry)
        .page("statePage").showCondition("[STATE]=\"Open\"").optional(TaskListCase::getNotes);
    var registry = new ResolvedConfigRegistry(List.of(builder.build()));
    var beans = new DefaultListableBeanFactory();
    beans.registerSingleton("store", store);
    var stateRuntime = new TaskListRuntime(registry, MAPPER,
        (ObjectProvider) beans.getBeanProvider(TaskListDraftStore.class),
        (ObjectProvider) beans.getBeanProvider(TaskListHooks.class));
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"England","notes":"for the open state","savedPageIds":["first","statePage"]}""");
    var stateSession = stateRuntime.open("TL_CASE", TaskListFixtures.EVENT, CASE, state).orElseThrow();
    return (TaskListCase) stateSession.mergeForSubmit(new TaskListCase());
  }

  @Test
  public void aStateConditionMatchesTheStateOfTheCase() {
    assertThat(submittedInState("Open").getNotes()).isEqualTo("for the open state");
    assertThat(submittedInState("Closed").getNotes()).isNull();
  }

  @Test
  public void aStateConditionIsTreatedAsMetWhenTheStateIsNotKnown() {
    assertThat(submittedInState(null).getNotes()).isEqualTo("for the open state");
  }
  private static final String STORED_DRAFT = """
      {"country":"England","yourName":"B","savedPageIds":["aboutPage","contactDetails"]}""";

  @Test
  public void aSavedAnswerBeatsTheStoredCaseAtStart() {
    store.put(CASE, TaskListFixtures.EVENT, STORED_DRAFT);

    var started = (TaskListCase) session.mergeSavedAnswers(data("England", "A"), null);

    assertThat(started.getYourName()).isEqualTo("B");
  }

  @Test
  public void aSavedAnswerBeatsTheStoredCaseOnAMidEventOfAnotherPage() {
    store.put(CASE, TaskListFixtures.EVENT, STORED_DRAFT);

    var response = save("aboutPage", data("England", "A"));

    assertThat(response.getData().getYourName()).isEqualTo("B");
    assertThat(store.draft(CASE, TaskListFixtures.EVENT).get("yourName").asText()).isEqualTo("B");
  }

  @Test
  public void aSavedAnswerBeatsTheStoredCaseAtSubmit() {
    store.put(CASE, TaskListFixtures.EVENT, STORED_DRAFT);

    var submitted = (TaskListCase) session.mergeForSubmit(data("England", "A"));

    assertThat(submitted.getYourName()).isEqualTo("B");
  }

  @Test
  public void thePagesOwnPayloadStillBeatsTheDraftOnAMidEvent() {
    store.put(CASE, TaskListFixtures.EVENT, STORED_DRAFT);

    var response = save("contactDetails", data("England", "C"));

    assertThat(response.getData().getYourName()).isEqualTo("C");
    assertThat(store.draft(CASE, TaskListFixtures.EVENT).get("yourName").asText()).isEqualTo("C");
  }

  private TaskListSession sharedKeySession() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")).fields()
        .section("one", "One", s -> { }).page("pageOne").mandatory(TaskListCase::getCountry)
        .section("two", "Two", s -> { }).page("pageTwo").optional(TaskListCase::getCountry)
        .optional(TaskListCase::getYourName);
    var registry = new ResolvedConfigRegistry(List.of(builder.build()));
    var beans = new DefaultListableBeanFactory();
    beans.registerSingleton("store", store);
    beans.registerSingleton("hooks", hooks);
    return new TaskListRuntime(registry, MAPPER, (ObjectProvider) beans.getBeanProvider(TaskListDraftStore.class),
        (ObjectProvider) beans.getBeanProvider(TaskListHooks.class))
        .open("TL_CASE", TaskListFixtures.EVENT, CASE, "Open").orElseThrow();
  }

  @Test
  public void aKeyShownOnSeveralPagesCanBeClearedFromAnyOfThem() {
    var shared = sharedKeySession();
    var details = new CaseDetails<TaskListCase, State>();
    details.setId(CASE);
    details.setData(data("England", null));
    shared.midEvent("pageOne", details, details, null);
    assertThat(store.draft(CASE, TaskListFixtures.EVENT).get("country").asText()).isEqualTo("England");

    var cleared = new CaseDetails<TaskListCase, State>();
    cleared.setId(CASE);
    cleared.setData(data(null, "Ada"));
    var response = (AboutToStartOrSubmitResponse<TaskListCase, State>) shared.midEvent("pageTwo", cleared, cleared,
        null);

    assertThat(response.getData().getCountry()).isNull();
    assertThat(store.draft(CASE, TaskListFixtures.EVENT).has("country")).isFalse();
  }

  @Test
  public void theTabAndTheSubmitCheckAgreeWhenTheStoredCaseDisagreesWithTheDraft() {
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"England","claimsRent":"Yes","yourName":"Ada",
         "savedPageIds":["aboutPage","defendantPage","contactDetails"]}""");
    var stored = MAPPER.createObjectNode().put("claimsRent", "No");

    Map<String, String> tab = session.viewValues(stored);
    var answers = (TaskListCase) session.mergeForSubmit(new TaskListCase());

    assertThat(tab).containsKey("rentStatus");
    assertThat(tab.get("rentStatus")).isNotEqualTo("DONE");
    assertThat(session.incompleteErrors(answers)).isNotEmpty();

    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"England","claimsRent":"No","savedPageIds":["aboutPage","defendantPage","contactDetails"]}""");
    Map<String, String> noRent = runtime.open("TL_CASE", TaskListFixtures.EVENT, CASE, "Open").orElseThrow().viewValues(MAPPER.createObjectNode().put("claimsRent", "Yes"));
    assertThat(noRent).doesNotContainKey("rentStatus");
  }
  @Test
  public void aDraftThatCannotBeReadLeavesTheCaseViewAsItWas() {
    store.put(CASE, TaskListFixtures.EVENT, "{}");
    store.putRaw(CASE, TaskListFixtures.EVENT, "{not json");
    Map<String, JsonNode> projected = new java.util.HashMap<>();

    runtime.addViewFields("TL_CASE", CASE, "Open", projected);

    assertThat(projected).isEmpty();
  }

  private TaskListSession sessionWith(Consumer<FieldCollection.FieldCollectionBuilder<TaskListCase, State,
      Event.EventBuilder<TaskListCase, UserRole, State>>> declare) {
    var builder = TaskListFixtures.newBuilder();
    declare.accept(TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")).fields());
    var registry = new ResolvedConfigRegistry(List.of(builder.build()));
    var beans = new DefaultListableBeanFactory();
    beans.registerSingleton("store", store);
    beans.registerSingleton("hooks", hooks);
    return new TaskListRuntime(registry, MAPPER, (ObjectProvider) beans.getBeanProvider(TaskListDraftStore.class),
        (ObjectProvider) beans.getBeanProvider(TaskListHooks.class))
        .open("TL_CASE", TaskListFixtures.EVENT, CASE, "Open").orElseThrow();
  }

  @Test
  public void aFlagTheServiceDerivesAsNullIsClearedFromTheMergedAnswers() {
    store.put(CASE, TaskListFixtures.EVENT, """
        {"derivedFlag":"for-a-country-since-removed","savedPageIds":["aboutPage"]}""");

    var merged = (TaskListCase) session.mergeSavedAnswers(new TaskListCase(), null);

    assertThat(merged.getCountry()).isNull();
    assertThat(merged.getDerivedFlag()).isNull();
  }

  @Test
  public void aSectionWhoseLastPageIsHiddenIsCompletedByItsLastShownPage() {
    var conditional = sessionWith(fields -> fields
        .section("one", "One", s -> { })
        .page("pageA").mandatory(TaskListCase::getCountry)
        .page("pageB").showCondition("country!=\"Wales\"").optional(TaskListCase::getNotes));
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"Wales","savedPageIds":["pageA"]}""");

    assertThat(conditional.viewValues(MAPPER.createObjectNode())).containsEntry("oneStatus", "DONE");
  }

  @Test
  public void aSectionWhoseLastPageIsShownStillNeedsItSaved() {
    var conditional = sessionWith(fields -> fields
        .section("one", "One", s -> { })
        .page("pageA").mandatory(TaskListCase::getCountry)
        .page("pageB").showCondition("country!=\"Wales\"").optional(TaskListCase::getNotes));
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"England","savedPageIds":["pageA"]}""");

    assertThat(conditional.viewValues(MAPPER.createObjectNode())).containsEntry("oneStatus", "IN_PROGRESS");
  }

  private TaskListSession sharedNotesSession() {
    return sessionWith(fields -> fields
        .section("one", "One", s -> { })
        .page("pageC").mandatory(TaskListCase::getClaimsRent)
        .page("pageA").showCondition("claimsRent=\"No\"").optional(TaskListCase::getNotes)
        .section("two", "Two", s -> { })
        .page("pageB").showCondition("claimsRent=\"No\"").optional(TaskListCase::getNotes));
  }

  @Test
  public void aKeyShownOnSeveralPagesGoesWhenEveryPageItIsOnIsHidden() {
    var shared = sharedNotesSession();
    store.put(CASE, TaskListFixtures.EVENT, """
        {"claimsRent":"Yes","notes":"kept for a page that is hidden","savedPageIds":["pageC"]}""");

    var forMidEvent = (TaskListCase) shared.mergeSavedAnswers(new TaskListCase(), "pageC");
    var forSubmit = (TaskListCase) shared.mergeForSubmit(new TaskListCase());

    assertThat(forMidEvent.getNotes()).isNull();
    assertThat(forSubmit.getNotes()).isNull();
  }

  @Test
  public void aKeyShownOnSeveralPagesStaysWhileAnyPageItIsOnIsShown() {
    var shared = sharedNotesSession();
    store.put(CASE, TaskListFixtures.EVENT, """
        {"claimsRent":"No","notes":"for pages that are shown","savedPageIds":["pageC"]}""");

    assertThat(((TaskListCase) shared.mergeForSubmit(new TaskListCase())).getNotes())
        .isEqualTo("for pages that are shown");
  }

  @Data
  @Builder
  @NoArgsConstructor
  @AllArgsConstructor
  public static class DefaultedCase {
    @CCD(label = "Mode")
    @Builder.Default
    private String mode = "standard";
  }

  private TaskListSession defaultedSession() {
    var config = new ResolvedCCDConfig<>(DefaultedCase.class, State.class, UserRole.class, Map.of(),
        ImmutableSet.copyOf(State.values()));
    var builder = new ConfigBuilderImpl<>(config);
    builder.caseType("TL_DEFAULTED", "Task list", "Task list case type");
    builder.jurisdiction("TLJ", "Task list jurisdiction", "Jurisdiction");
    builder.decentralisedEvent(TaskListFixtures.EVENT, event -> SubmitResponse.<State>defaultResponse(),
            event -> event.caseData())
        .forStates(State.Open).name("Make a claim").grant(Permission.CRU, UserRole.LOCAL_AUTHORITY)
        .taskList(t -> t.tab("nextSteps")).fields()
        .section("one", "One", s -> { }).page("pageOne").mandatory(DefaultedCase::getMode);
    var registry = new ResolvedConfigRegistry(List.of(builder.build()));
    var beans = new DefaultListableBeanFactory();
    beans.registerSingleton("store", store);
    return new TaskListRuntime(registry, MAPPER, (ObjectProvider) beans.getBeanProvider(TaskListDraftStore.class),
        (ObjectProvider) beans.getBeanProvider(TaskListHooks.class))
        .open("TL_DEFAULTED", TaskListFixtures.EVENT, CASE, "Open").orElseThrow();
  }

  @Test
  public void aValueTheCaseTypeDefaultsToIsNotAnAnswerUntilItsPageIsSaved() {
    var defaulted = defaultedSession();
    store.put(CASE, TaskListFixtures.EVENT, """
        {"savedPageIds":[]}""");
    assertThat(defaulted.viewValues(MAPPER.createObjectNode())).containsEntry("oneStatus", "AVAILABLE");

    store.put(CASE, TaskListFixtures.EVENT, """
        {"savedPageIds":["pageOne"]}""");
    assertThat(defaultedSession().viewValues(MAPPER.createObjectNode())).containsEntry("oneStatus", "DONE");
  }

  @Test
  public void aFailureOpeningTheTaskListOnlyLeavesItsFieldsOutOfTheCaseView() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.threeSections(builder);
    var withoutStore = new TaskListRuntime(new ResolvedConfigRegistry(List.of(builder.build())), MAPPER,
        (ObjectProvider) new DefaultListableBeanFactory().getBeanProvider(TaskListDraftStore.class),
        (ObjectProvider) new DefaultListableBeanFactory().getBeanProvider(TaskListHooks.class));
    Map<String, JsonNode> projected = new java.util.HashMap<>();

    withoutStore.addViewFields("TL_CASE", CASE, "Open", projected);

    assertThat(projected).isEmpty();
  }

  private TaskListSession routingSession() {
    return sessionWith(fields -> fields
        .section("one", "One", s -> { })
        .page("pageOne").mandatory(TaskListCase::getCountry).readonly(TaskListCase::getNotes)
        .page("pageTwo").showCondition("notes=\"open\"").mandatory(TaskListCase::getYourName));
  }

  @Test
  public void theTabAndTheSubmitCheckAgreeWhenAStoredRoutingValueChangedAfterTheDraftWasSaved() {
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"England","notes":"open","savedPageIds":["pageOne"]}""");
    var projected = MAPPER.createObjectNode().put("notes", "closed");
    var stored = data("England", null);
    stored.setNotes("closed");

    var view = routingSession().viewValues(projected);
    var submit = routingSession();
    var merged = submit.mergeForSubmit(stored);

    assertThat(view).containsEntry("oneStatus", "DONE");
    assertThat(submit.incompleteErrors(merged)).isEmpty();
  }

  @Test
  public void aPageThatDependsOnAnAnswerOfAHiddenPageIsHiddenToo() {
    var chained = sessionWith(fields -> fields
        .section("one", "One", s -> { })
        .page("pageC").mandatory(TaskListCase::getCountry)
        .page("pageA").showCondition("country=\"England\"").mandatory(TaskListCase::getClaimsRent)
        .page("pageB").showCondition("claimsRent=\"Yes\"").mandatory(TaskListCase::getNotes));
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"Wales","claimsRent":"Yes","savedPageIds":["pageC"]}""");

    assertThat(chained.viewValues(MAPPER.createObjectNode())).containsEntry("oneStatus", "DONE");
    var submitted = (TaskListCase) chained.mergeForSubmit(new TaskListCase());
    assertThat(submitted.getClaimsRent()).isNull();
    assertThat(chained.incompleteErrors(submitted)).isEmpty();
  }

  @Test
  public void anEmptyObjectStoredForAFieldThatDefaultsToNullIsKept() {
    save("aboutPage", data("England", null));

    var merged = (TaskListCase) session.mergeSavedAnswers(
        TaskListCase.builder().defendant(new TaskListCase.Person()).build(), "contactDetails");

    assertThat(merged.getDefendant()).isNotNull();
  }

  @Test
  public void anEntryPageRuleThatReturnsNoPageOfTheSectionFallsBackToTheFirstShownPage() {
    var wrong = sessionWith(fields -> fields
        .section("one", "One", s -> s.entryPage(data -> null).completedBy(data -> Set.of("nowhere")))
        .page("pageA").showCondition("country=\"England\"").optional(TaskListCase::getNotes)
        .page("pageB").mandatory(TaskListCase::getCountry));
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"Wales","savedPageIds":["pageA","pageB"]}""");

    var view = wrong.viewValues(MAPPER.createObjectNode());

    assertThat(view).containsEntry("oneEntryPage", "pageB").containsEntry("oneStatus", "IN_PROGRESS");
  }

  private TaskListSession hiddenFirstPageSession() {
    return sessionWith(fields -> fields
        .section("one", "One", s -> { })
        .page("pageA").showCondition("country=\"England\"").optional(TaskListCase::getNotes)
        .page("pageB").mandatory(TaskListCase::getCountry));
  }

  @Test
  public void aSectionEntersAtItsFirstShownPageByDefault() {
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"Wales","savedPageIds":[]}""");

    assertThat(hiddenFirstPageSession().viewValues(MAPPER.createObjectNode())).containsEntry("oneEntryPage", "pageB");
  }

  @Test
  public void withNoDraftTheHiddenPagesAreStillWorkedOutFromTheCase() {
    var projected = MAPPER.createObjectNode().put("country", "Wales");

    assertThat(hiddenFirstPageSession().viewValues(projected)).containsEntry("oneEntryPage", "pageB");
  }

  @Test
  public void aPageHiddenInAnEarlyPassKeepsItsAnswersWhenTheFinalHiddenSetShowsItAgain() {
    var circular = sessionWith(fields -> fields
        .section("one", "One", s -> { })
        .page("pageX").mandatory(TaskListCase::getClaimsRent)
        .page("pageB").showCondition("claimsRent=\"Yes\"").mandatory(TaskListCase::getCountry)
        .page("pageA").showCondition("country!=\"Yes\"").mandatory(TaskListCase::getYourName));
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"Yes","claimsRent":"No","yourName":"Ada","savedPageIds":["pageX","pageA"]}""");

    var submitted = (TaskListCase) circular.mergeForSubmit(new TaskListCase());

    assertThat(submitted.getYourName()).isEqualTo("Ada");
    assertThat(circular.incompleteErrors(submitted)).isEmpty();
  }

  @Test
  public void aPageWhoseOnlyQuestionIsAskedOnAnotherPageToIsStillAQuestionPage() {
    var rent = sessionWith(fields -> fields
        .section("one", "One", s -> { })
        .page("pageC").mandatory(TaskListCase::getCountry)
        .page("pageEngland").showCondition("country=\"England\"").mandatory(TaskListCase::getNotes)
        .page("pageWales").showCondition("country=\"Wales\"").mandatory(TaskListCase::getNotes));
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"England","savedPageIds":["pageC","pageEngland"]}""");
    assertThat(rent.viewValues(MAPPER.createObjectNode())).containsEntry("oneStatus", "IN_PROGRESS");

    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"England","notes":"750","savedPageIds":["pageC","pageEngland"]}""");
    var answered = sessionWith(fields -> fields
        .section("one", "One", s -> { })
        .page("pageC").mandatory(TaskListCase::getCountry)
        .page("pageEngland").showCondition("country=\"England\"").mandatory(TaskListCase::getNotes)
        .page("pageWales").showCondition("country=\"Wales\"").mandatory(TaskListCase::getNotes));
    assertThat(answered.viewValues(MAPPER.createObjectNode())).containsEntry("oneStatus", "DONE");
  }

  @Test
  public void aMemberTheUserClearedDoesNotComeBackFromTheStoredCase() {
    store.put(CASE, TaskListFixtures.EVENT, """
        {"defendant":{"firstName":"Bob"},"savedPageIds":["defendantPage"]}""");
    var stored = TaskListCase.builder().defendant(TaskListCase.Person.builder().firstName("Bob")
        .contact(TaskListCase.Contact.builder().phone("1").build()).build()).build();

    var merged = (TaskListCase) session.mergeSavedAnswers(stored, "contactDetails");

    assertThat(merged.getDefendant().getFirstName()).isEqualTo("Bob");
    assertThat(merged.getDefendant().getContact()).isNull();
  }

  @Test
  public void anEmptyDraftIsTreatedLikeAMissingOne() {
    var noDraft = session.viewValues(MAPPER.createObjectNode());
    var payload = data("England", "Ada");

    for (String empty : new String[] {"{}", "{\"savedPageIds\":[]}"}) {
      store.put(CASE, TaskListFixtures.EVENT, empty);
      var fresh = runtime.open("TL_CASE", TaskListFixtures.EVENT, CASE, "Open").orElseThrow();

      assertThat(fresh.viewValues(MAPPER.createObjectNode())).isEqualTo(noDraft);
      assertThat(fresh.mergeForSubmit(payload)).isSameAs(payload);
    }
    hooks.submitWithoutDraft = true;
    assertThat(runtime.open("TL_CASE", TaskListFixtures.EVENT, CASE, "Open").orElseThrow()
        .incompleteErrors(payload)).isEmpty();
  }

  @SuppressWarnings("rawtypes")
  static class RawHooks implements TaskListHooks {
  }

  private TaskListRuntime runtimeWithHooks(TaskListHooks<?>... beans) {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.threeSections(builder);
    var factory = new DefaultListableBeanFactory();
    factory.registerSingleton("store", store);
    for (int i = 0; i < beans.length; i++) {
      factory.registerSingleton("hooks" + i, beans[i]);
    }
    return new TaskListRuntime(new ResolvedConfigRegistry(List.of(builder.build())), MAPPER,
        (ObjectProvider) factory.getBeanProvider(TaskListDraftStore.class),
        (ObjectProvider) factory.getBeanProvider(TaskListHooks.class));
  }

  @Test
  public void hooksWhoseCaseTypeCannotBeResolvedAreRefused() {
    var unresolvable = runtimeWithHooks((TaskListHooks<?>) new RawHooks());

    assertThatThrownBy(() -> unresolvable.open("TL_CASE", TaskListFixtures.EVENT, CASE, "Open"))
        .isInstanceOf(IllegalStateException.class).hasMessageContaining("RawHooks")
        .hasMessageContaining("does not say which case data type");
  }

  @Test
  public void twoHooksForTheSameCaseTypeAreRefused() {
    var ambiguous = runtimeWithHooks(new ConditionalHooks(), new ConditionalHooks());

    assertThatThrownBy(() -> ambiguous.open("TL_CASE", TaskListFixtures.EVENT, CASE, "Open"))
        .isInstanceOf(IllegalStateException.class).hasMessageContaining("More than one TaskListHooks bean");
  }

  @Test
  public void aHiddenPagesDraftAnswerIsNotOverwrittenByTheStoredCasesStaleValue() {
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"England","notes":"new","savedPageIds":["aboutPage","notesPage"]}""");
    var stored = data("Wales", null);
    stored.setNotes("old");

    save("aboutPage", stored);

    assertThat(store.draft(CASE, TaskListFixtures.EVENT).get("notes").asText()).isEqualTo("new");

    var stale = data("England", null);
    stale.setNotes("old");
    var shownAgain = save("aboutPage", stale);

    assertThat(shownAgain.getData().getNotes()).isEqualTo("new");
  }

  @Test
  public void aSectionWhoseEveryPageIsHiddenDoesNotApplyAndDoesNotBlockTheSubmit() {
    var sections = sessionWith(fields -> fields
        .section("one", "One", s -> { }).page("pageOne").mandatory(TaskListCase::getCountry)
        .section("two", "Two", s -> s.requires("one")).page("pageTwo").showCondition("country=\"England\"")
        .mandatory(TaskListCase::getNotes));
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"Wales","savedPageIds":["pageOne"]}""");

    assertThat(sections.viewValues(MAPPER.createObjectNode())).containsEntry("oneStatus", "DONE")
        .doesNotContainKey("twoStatus");
    assertThat(sections.incompleteErrors(sections.mergeForSubmit(new TaskListCase()))).isEmpty();
  }

  @Test
  public void aCallbackClearingAKeyShownOnTwoPagesUnsavesBoth() {
    var shared = sessionWith(fields -> fields
        .section("one", "One", s -> { })
        .page("pageA").optional(TaskListCase::getNotes)
        .page("pageB").optional(TaskListCase::getNotes)
        .page("pageC").optional(TaskListCase::getCountry));
    java.util.function.BiConsumer<String, MidEvent<TaskListCase, State>> run = (page, handler) -> {
      var details = new CaseDetails<TaskListCase, State>();
      details.setId(CASE);
      details.setData(data("England", null));
      details.getData().setNotes("kept");
      shared.midEvent(page, details, details, handler);
    };
    run.accept("pageA", null);
    run.accept("pageB", null);

    run.accept("pageC", (details, before) -> {
      details.getData().setNotes(null);
      return AboutToStartOrSubmitResponse.<TaskListCase, State>builder().data(details.getData()).build();
    });

    assertThat(savedPages()).containsExactly("pageC");
  }

  @Test
  public void aPageThatMayCompleteTheSectionButDoesNotForThisDataIsStillSavedWhenItChangesAnAnswer() {
    var rule = sessionWith(fields -> fields
        .section("one", "One", s -> s.completedBy(data -> Set.of("pageB")).possibleCompletedBy("pageA"))
        .page("pageA").mandatory(TaskListCase::getCountry)
        .page("pageB").optional(TaskListCase::getNotes));
    java.util.function.BiConsumer<String, String> saveCountry = (page, country) -> {
      var details = new CaseDetails<TaskListCase, State>();
      details.setId(CASE);
      details.setData(data(country, null));
      rule.midEvent(page, details, details, null);
    };

    saveCountry.accept("pageA", "England");
    saveCountry.accept("pageA", "Wales");

    assertThat(savedPages()).containsExactly("pageA");
  }

  @Test
  public void aHiddenDeclaredCompletingPageFallsBackToTheLastShownPage() {
    var hiddenCompleting = sessionWith(fields -> fields
        .section("one", "One", s -> s.completedBy("pageB"))
        .page("pageA").mandatory(TaskListCase::getCountry)
        .page("pageB").showCondition("country=\"England\"").optional(TaskListCase::getNotes));
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"Wales","savedPageIds":["pageA"]}""");

    assertThat(hiddenCompleting.viewValues(MAPPER.createObjectNode())).containsEntry("oneStatus", "DONE");
  }

  @Test
  public void aClearedFieldWithAnInitialiserStaysNullThroughMergeAndSubmit() {
    store.put(CASE, TaskListFixtures.EVENT, """
        {"savedPageIds":["pageOne"]}""");
    var cleared = new DefaultedCase(null);

    var started = (DefaultedCase) defaultedSession().mergeSavedAnswers(cleared, null);
    var submitted = (DefaultedCase) defaultedSession().mergeForSubmit(cleared);

    assertThat(started.getMode()).isNull();
    assertThat(submitted.getMode()).isNull();
  }

  @Test
  public void anEntryPageRuleReturningAHiddenPageFallsBackToTheFirstShownPage() {
    var hidden = sessionWith(fields -> fields
        .section("one", "One", s -> s.entryPage(data -> "pageA"))
        .page("pageA").showCondition("country=\"England\"").optional(TaskListCase::getNotes)
        .page("pageB").mandatory(TaskListCase::getCountry));
    store.put(CASE, TaskListFixtures.EVENT, """
        {"country":"Wales","savedPageIds":[]}""");

    assertThat(hidden.viewValues(MAPPER.createObjectNode())).containsEntry("oneEntryPage", "pageB");
  }

  @Test
  public void theSubmitWithoutDraftHookIsToldWhichCaseAndEvent() {
    var seen = new java.util.ArrayList<String>();
    var told = new TaskListHooks<TaskListCase>() {
      @Override
      public boolean submitWithoutDraftAllowed(long caseReference, String eventId, TaskListCase caseData) {
        seen.add(caseReference + "/" + eventId);
        return false;
      }
    };
    var withHook = runtimeWithHooks(told).open("TL_CASE", TaskListFixtures.EVENT, CASE, "Open").orElseThrow();

    assertThat(withHook.incompleteErrors(new TaskListCase())).isNotEmpty();
    assertThat(seen).containsExactly(CASE + "/" + TaskListFixtures.EVENT);
  }

  @Test
  public void aPageLabelIsExposedOnTheEventsPages() {
    var labelled = sessionWith(fields -> fields
        .section("one", "One", s -> { })
        .page("pageA").pageLabel("About the claim").optional(TaskListCase::getNotes)
        .page("pageB").optional(TaskListCase::getCountry));

    assertThat(labelled.taskList().getEventPages().pageLabel("pageA")).contains("About the claim");
    assertThat(labelled.taskList().getEventPages().pageLabel("pageB")).isEmpty();
  }
}
