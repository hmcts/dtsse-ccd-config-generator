package uk.gov.hmcts.ccd.sdk.tasklist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.common.collect.ImmutableSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import org.junit.Test;
import uk.gov.hmcts.ccd.sdk.ConfigBuilderImpl;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.api.Event;
import uk.gov.hmcts.ccd.sdk.api.Field;
import uk.gov.hmcts.ccd.sdk.api.Permission;
import uk.gov.hmcts.ccd.sdk.api.TabField;
import uk.gov.hmcts.reform.fpl.enums.State;
import uk.gov.hmcts.reform.fpl.enums.UserRole;

/** The summary page, start again event and wording a task list can opt into. */
@SuppressWarnings({"unchecked", "rawtypes"})
public class TaskListExtrasTest {

  private static ConfigBuilderImpl<TaskListCase, State, UserRole> declare(Consumer<TaskListBuilder> extras) {
    return declare(extras, event -> event);
  }

  private static ConfigBuilderImpl<TaskListCase, State, UserRole> declare(Consumer<TaskListBuilder> extras,
      UnaryOperator<Event.EventBuilder<TaskListCase, UserRole, State>> grants) {
    var builder = TaskListFixtures.newBuilder();
    grants.apply(TaskListFixtures.event(builder).grantHistoryOnly(UserRole.HMCTS_ADMIN))
        .taskList(t -> {
          t.tab("nextSteps").submitSection("checkAndSubmit");
          extras.accept(t);
        }).fields()
        .section("aboutYou", "About you", s -> { })
        .page("aboutPage").mandatory(TaskListCase::getCountry)
        .page("contactPage").optional(TaskListCase::getYourEmail)
        .section("checkAndSubmit", "Check and submit", s -> { })
        .page("sotPage").mandatory(TaskListCase::getStatementOfTruth);
    return builder;
  }

  private static List<Field.FieldBuilder> fieldsOnPage(Event<?, ?, ?> event, String page) {
    return (List<Field.FieldBuilder>) event.getFields().getFields().stream()
        .filter(builder -> page.equals(((Field.FieldBuilder) builder).build().getPage())).toList();
  }

  @Test
  public void theSummaryPageIsTheFirstPageOfTheSubmitSectionWithAHiddenFieldAndTwoLabels() {
    var config = declare(t -> t.summaryPage("checkAnswers", "Check your answers", "Check before you submit."))
        .build();
    var event = config.getEvents().get(TaskListFixtures.EVENT);

    assertThat(event.getTaskList().getSections().get(1).getPageIds())
        .containsExactly("checkAnswers", "checkAnswersNotReady", "sotPage");
    assertThat(event.getFields().getPageLabels()).containsEntry("checkAnswers", "Check your answers");
    assertThat(event.getFields().getPagesToMidEvent()).containsKey("checkAnswers");
    List<Field> page = fieldsOnPage(event, "checkAnswers").stream().map(Field.FieldBuilder::build).toList();
    assertThat(page).extracting(Field::getId)
        .containsExactly("makeClaimSummary", "makeClaimSummaryIntro", "makeClaimSummaryAnswers");
    assertThat(page.get(0).getShowCondition()).isEqualTo(TaskListTab.NEVER_SHOW);
    assertThat(page.get(0).isRetainHiddenValue()).isTrue();
    assertThat(page.get(1).getLabel()).isEqualTo("<p class=\"govuk-body\">Check before you submit.</p>");
    assertThat(page.get(2).getLabel()).isEqualTo("${makeClaimSummary}");
  }

  @Test
  public void aPageAfterTheSummaryPageIsShownInItsPlaceWhileItsSectionIsNotAvailable() {
    var config = declare(t -> t.summaryPage("checkAnswers", "Check your answers", "Check before you submit."))
        .build();
    var event = config.getEvents().get(TaskListFixtures.EVENT);

    assertThat(event.getFields().getPageLabels())
        .containsEntry("checkAnswersNotReady", "Complete the other sections first");
    assertThat(event.getFields().getPageShowConditions())
        .containsEntry("checkAnswersNotReady", "makeClaimSummaryNotReady=\"*\"");
    assertThat(event.getFields().getPagesToMidEvent()).containsKey("checkAnswersNotReady");
    List<Field> page = fieldsOnPage(event, "checkAnswersNotReady").stream().map(Field.FieldBuilder::build).toList();
    assertThat(page).extracting(Field::getId)
        .containsExactly("makeClaimSummaryNotReady", "makeClaimSummaryNotReadyText");
    assertThat(page.get(0).getShowCondition()).isEqualTo(TaskListTab.NEVER_SHOW);
    assertThat(page.get(0).isRetainHiddenValue()).isTrue();
    assertThat(page.get(1).getLabel()).isEqualTo("${makeClaimSummaryNotReady}");
  }

  @Test
  public void thePagesAfterTheSummaryPageKeepTheirOrderAndTheEarlierOnesAreUntouched() {
    var config = declare(t -> t.summaryPage("aboutYou", "checkAnswers", "Check your answers", "Check.")).build();
    var event = config.getEvents().get(TaskListFixtures.EVENT);

    assertThat(event.getTaskList().getSections().getFirst().getPageIds())
        .containsExactly("checkAnswers", "checkAnswersNotReady", "aboutPage", "contactPage");
    java.util.Map<String, Integer> order = new java.util.LinkedHashMap<>();
    for (Object builder : event.getFields().getFields()) {
      Field field = ((Field.FieldBuilder) builder).build();
      order.put(field.getPage(), field.getPageDisplayOrder());
    }
    assertThat(order).containsEntry("checkAnswers", 1).containsEntry("checkAnswersNotReady", 2)
        .containsEntry("aboutPage", 3).containsEntry("contactPage", 4).containsEntry("sotPage", 5);
  }

  @Test
  public void theGeneratedFieldsAreGeneratedCaseFields() {
    var config = declare(t -> t.summaryPage("checkAnswers", "Check your answers", "Check.")
        .startAgain("Start again", "Start your claim again", "All answers are deleted.", "Delete them?")).build();
    var taskList = config.getEvents().get(TaskListFixtures.EVENT).getTaskList();

    assertThat(TaskListTab.fieldTypes(taskList)).containsEntry("makeClaimSummary", "TextArea")
        .containsEntry("makeClaimStartAgainConfirm", "YesOrNo")
        .containsEntry("makeClaimTaskListStarted", "Text");
    assertThat(TaskListTab.generatedFieldIds(config.getEvents().values()))
        .contains("makeClaimSummary", "makeClaimStartAgainConfirm");
  }

  @Test
  public void aPageIdThatTheEventAlreadyDeclaresIsRefused() {
    var builder = declare(t -> t.summaryPage("sotPage", "Check", "Check."));

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("'sotPage' is also a page the event declares");
  }

  @Test
  public void aSummarySectionThatIsNotDeclaredIsRefused() {
    var builder = declare(t -> t.summaryPage("nowhere", "checkAnswers", "Check", "Check."));

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("opens section 'nowhere'");
  }

  @Test
  public void aSummaryFieldIdLongerThanCcdAllowsIsRefused() {
    var builder = TaskListFixtures.newBuilder();
    builder.decentralisedEvent("aneventwithanidthatissolongitcannottakeasuffixinccdatallbecauseitisfarmorethansixtyfivecharacters",
            event -> null, event -> event.caseData())
        .forStates(State.Open).name("Make").grant(Permission.CRU, UserRole.LOCAL_AUTHORITY)
        .taskList(t -> t.tab("nextSteps").submitSection("s").summaryPage("p", "Check", "Check.")).fields()
        .section("s", "S", section -> { }).page("a").mandatory(TaskListCase::getCountry);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("is longer than the 70 characters CCD allows");
  }

  @Test
  public void aSummaryFieldThatClashesWithACaseFieldIsRefused() {
    var clashing = TaskListFixtures.newBuilder();
    clashing.decentralisedEvent("claim", event -> null, event -> event.caseData())
        .forStates(State.Open).name("Make").grant(Permission.CRU, UserRole.LOCAL_AUTHORITY)
        .taskList(t -> t.tab("nextSteps").submitSection("s").summaryPage("p", "Check", "Check.")).fields()
        .section("s", "S", section -> { }).page("a").mandatory(TaskListCase::getYourName);
    clashing.event("claimSummary").forState(State.Open).name("Other")
        .grant(Permission.CRU, UserRole.LOCAL_AUTHORITY).fields().page("x").label("claimSummary", "A label");

    assertThatThrownBy(clashing::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("clashes with a case field of the same name");
  }

  @Test
  public void startAgainAddsAnEventForTheSameStatesAndRolesButNotHistoryOnly() {
    var config = declare(t -> t.startAgain("Start again", "Start your claim again", "All answers are deleted.",
        "Delete them?")).build();

    Event<TaskListCase, UserRole, State> source = config.getEvents().get(TaskListFixtures.EVENT);
    Event<TaskListCase, UserRole, State> again = config.getEvents().get("makeClaimStartAgain");
    assertThat(again.getName()).isEqualTo("Start your claim again");
    assertThat(again.getPreState()).isEqualTo(source.getPreState());
    assertThat(again.getPostState()).isEqualTo(source.getPreState());
    assertThat(again.getShowCondition()).isEqualTo(TaskListTab.NEVER_SHOW);
    assertThat(again.hasSubmitHandler()).isTrue();
    assertThat(again.getTaskList()).isNull();
    assertThat(again.getGrants().keySet()).containsExactly(UserRole.LOCAL_AUTHORITY);
    assertThat(again.getGrants().get(UserRole.LOCAL_AUTHORITY)).containsExactlyInAnyOrder(
        Permission.C, Permission.R, Permission.U);
    List<Field> fields = ((List<Field.FieldBuilder>) again.getFields().getFields()).stream()
        .map(Field.FieldBuilder::build).toList();
    assertThat(fields).extracting(Field::getId).containsExactly("makeClaimStartAgainWarning",
        "makeClaimStartAgainConfirm");
    assertThat(fields).extracting(Field::getPage).containsOnly("startAgain");
    assertThat(fields.get(0).getLabel()).isEqualTo("<p class=\"govuk-body\">All answers are deleted.</p>");
    assertThat(fields.get(1).getContext()).isEqualTo(uk.gov.hmcts.ccd.sdk.api.DisplayContext.Mandatory);
    assertThat(fields.get(1).getCaseEventFieldLabel()).isEqualTo("Delete them?");
    assertThat(again.getFields().getPageLabels()).containsEntry("startAgain", "Start your claim again");
  }

  @Test
  public void summaryUnavailableWithoutASummaryPageIsRefused() {
    var builder = declare(t -> t.summaryUnavailable("<p>Unavailable</p>"));

    assertThatThrownBy(builder::build)
        .hasMessageContaining("summaryUnavailable is set but the event declares no summary page");
  }

  @Test
  public void startAgainRolesLimitTheGeneratedEventToTheRolesNamed() {
    var config = declare(t -> t.startAgain("Start again", "Start your claim again", "Warn", "Ask?")
        .startAgainRoles(UserRole.CAFCASS),
        event -> event.grant(Permission.CRU, UserRole.CAFCASS)).build();

    assertThat(config.getEvents().get("makeClaimStartAgain").getGrants().keySet()).containsExactly(UserRole.CAFCASS);
  }

  @Test
  public void aRoleThatCannotCreateGetsNoStartAgainGrantByDefault() {
    var config = declare(t -> t.startAgain("Start again", "Start your claim again", "Warn", "Ask?"),
        event -> event.grant(Set.of(Permission.R), UserRole.CAFCASS)).build();

    assertThat(config.getEvents().get("makeClaimStartAgain").getGrants().keySet())
        .containsExactly(UserRole.LOCAL_AUTHORITY);
  }

  @Test
  public void startAgainWithNoRoleThatCanStartAgainIsRefused() {
    var builder = TaskListFixtures.newBuilder();
    builder.decentralisedEvent(TaskListFixtures.EVENT, event -> uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse
            .<State>defaultResponse(), event -> event.caseData())
        .forStates(State.Open).name("Make a claim").grant(Set.of(Permission.R), UserRole.LOCAL_AUTHORITY)
        .taskList(t -> t.tab("nextSteps").startAgain("Start again", "Start your claim again", "Warn", "Ask?"))
        .fields()
        .section("a", "A", s -> { }).page("p").mandatory(TaskListCase::getCountry);

    assertThatThrownBy(builder::build).hasMessageContaining("Event 'makeClaim' task list: startAgain is set but no role");
  }

  @Test
  public void startAgainRolesWithoutAGrantOnTheTaskListEventAreRefused() {
    var builder = declare(t -> t.startAgain("Start again", "Start your claim again", "Warn", "Ask?")
        .startAgainRoles(UserRole.CAFCASS));

    assertThatThrownBy(builder::build).hasMessageContaining("startAgainRoles names");
  }

  @Test
  public void startAgainRolesThatAreHistoryOnlyOrCannotCreateAreRefused() {
    var historyOnly = declare(t -> t.startAgain("Start again", "Start your claim again", "Warn", "Ask?")
        .startAgainRoles(UserRole.HMCTS_ADMIN));
    var readOnly = declare(t -> t.startAgain("Start again", "Start your claim again", "Warn", "Ask?")
        .startAgainRoles(UserRole.CAFCASS),
        event -> event.grant(Set.of(Permission.R), UserRole.CAFCASS));

    assertThatThrownBy(historyOnly::build).hasMessageContaining("startAgainRoles names 'caseworker-publiclaw-courtadmin'");
    assertThatThrownBy(readOnly::build).hasMessageContaining("startAgainRoles names 'caseworker-publiclaw-cafcass'");
  }

  @Test
  public void startAgainRolesWithoutStartAgainAreRefused() {
    var builder = declare(t -> t.startAgainRoles(UserRole.LOCAL_AUTHORITY));

    assertThatThrownBy(builder::build)
        .hasMessageContaining("startAgainRoles is set but the event declares no start again");
  }

  @Test
  public void startAgainEndButtonLabelDefaultsToSaveAndContinueAndCanBeSet() {
    var defaulted = declare(t -> t.startAgain("Start again", "Start your claim again", "Warn", "Ask?")).build();
    var custom = declare(t -> t.startAgain("Start again", "Start your claim again", "Warn", "Ask?",
        "Continue")).build();

    assertThat(defaulted.getEvents().get("makeClaimStartAgain").getEndButtonLabel()).isEqualTo("Save and continue");
    assertThat(custom.getEvents().get("makeClaimStartAgain").getEndButtonLabel()).isEqualTo("Continue");
  }

  @Test
  public void startAgainEventNamesLongerThanCcdAllowsAreRefused() {
    var builder = declare(t -> t.startAgain("Start again", "A name that is far too long for CCD", "Warn", "Ask?"));

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("longer than the 30 characters");
  }

  @Test
  public void startAgainRefusesAnEventTheServiceAlreadyDeclaresWithThatId() {
    var builder = declare(t -> t.startAgain("Start again", "Start again", "Warn", "Ask?"));
    builder.event("makeClaimStartAgain").forState(State.Open).name("Clash");

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("declares an event with that ID");
  }

  @Test
  public void theTabShowsTheIntroStartAgainAndCancelAroundTheList() {
    var config = declare(t -> t
        .intro("Provide more details", "Saved from here.", "Resume claim", "You have answered some questions.")
        .startAgain("Start again", "Start your claim again", "Warn", "Ask?")
        .cancelLink("Cancel", "/cases")).build();

    List<TabField> fields = config.getTabs().getFirst().getFields();
    assertThat(fields).extracting(TabField::getId).contains("makeClaimTaskListStarted");
    int list = indexOf(fields, "taskList_aboutYou_available");
    assertThat(indexOf(fields, "taskList_makeClaim_introStart")).isLessThan(list);
    assertThat(indexOf(fields, "taskList_makeClaim_introResume")).isLessThan(list);
    assertThat(indexOf(fields, "taskList_makeClaim_startAgain")).isGreaterThan(indexOf(fields, "taskList_checkAndSubmit_done"));
    assertThat(indexOf(fields, "taskList_makeClaim_cancel")).isGreaterThan(indexOf(fields, "taskList_makeClaim_startAgain"));

    TabField start = fields.get(indexOf(fields, "taskList_makeClaim_introStart"));
    assertThat(start.getShowCondition()).isEqualTo("makeClaimTaskListStarted=\"No\"");
    assertThat(start.getLabel()).isEqualTo(
        "<h2 class=\"govuk-heading-m\">Provide more details</h2><p class=\"govuk-body\">Saved from here.</p>");
    assertThat(fields.get(indexOf(fields, "taskList_makeClaim_introResume")).getShowCondition())
        .isEqualTo("makeClaimTaskListStarted=\"Yes\"");
    TabField again = fields.get(indexOf(fields, "taskList_makeClaim_startAgain"));
    assertThat(again.getShowCondition()).isEqualTo("makeClaimTaskListStarted=\"Yes\"");
    assertThat(again.getLabel()).contains("/cases/case-details/TLJ/TL_CASE/${[CASE_REFERENCE]}/trigger/makeClaimStartAgain")
        .contains(">Start again</a>");
    TabField cancel = fields.get(indexOf(fields, "taskList_makeClaim_cancel"));
    assertThat(cancel.getShowCondition()).isEqualTo("makeClaimTaskListShown=\"Yes\"");
    assertThat(cancel.getLabel()).contains("href=\"/cases\"").contains(">Cancel</a>");
  }

  @Test
  public void theWordingIsEscaped() {
    var config = declare(t -> t.intro("A & B", "<b>x</b>", "R", "R").cancelLink("<i>Go</i>", "/a?b=1&c=2")).build();

    List<TabField> fields = config.getTabs().getFirst().getFields();
    assertThat(fields.get(indexOf(fields, "taskList_makeClaim_introStart")).getLabel())
        .contains("A &amp; B").contains("&lt;b&gt;x&lt;/b&gt;");
    assertThat(fields.get(indexOf(fields, "taskList_makeClaim_cancel")).getLabel())
        .contains("&lt;i&gt;Go&lt;/i&gt;").contains("href=\"/a?b=1&amp;c=2\"");
  }

  @Test
  public void aTaskListWithNoExtrasGeneratesNone() {
    var config = declare(t -> { }).build();

    assertThat(config.getEvents()).containsOnlyKeys(TaskListFixtures.EVENT);
    assertThat(TaskListTab.fieldTypes(config.getEvents().get(TaskListFixtures.EVENT).getTaskList()).keySet())
        .doesNotContain("makeClaimSummary", "makeClaimTaskListStarted", "makeClaimStartAgainConfirm");
  }

  @Test
  public void theSummaryPageDoesNotKeepASectionApplyingWhoseOwnPagesAreAllHidden() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps").submitSection("submit")
        .summaryPage("check", "Check", "Check.")).fields()
        .section("about", "About", s -> { }).page("aboutPage").mandatory(TaskListCase::getCountry)
        .section("submit", "Submit", s -> { }).page("sotPage").showCondition("country=\"Wales\"")
        .mandatory(TaskListCase::getStatementOfTruth);
    var taskList = builder.build().getEvents().get(TaskListFixtures.EVENT).getTaskList();

    var statuses = taskList.statuses(new TaskListCase(), java.util.Set.of(), java.util.Set.of("sotPage"),
        section -> new TaskList.QuestionProgress(1, 0));

    assertThat(statuses).extracting(status -> status.section().getId()).containsExactly("about");
  }

  @Test
  public void theSummarySectionDefaultsToTheSubmitSectionOnce() {
    var taskList = declare(t -> t.summaryPage("check", "Check", "Check.")).build().getEvents()
        .get(TaskListFixtures.EVENT).getTaskList();

    assertThat(taskList.getSummaryPage().sectionId()).isEqualTo("checkAndSubmit");
    assertThat(taskList.getSummaryPage()).isSameAs(taskList.getSummaryPage());
  }

  @Test
  public void theStartedFieldIsYesOnceASectionIsInProgressOrDone() {
    ResolvedCCDConfig<TaskListCase, State, UserRole> config = declare(t -> t.intro("a", "b", "c", "d")).build();
    var taskList = config.getEvents().get(TaskListFixtures.EVENT).getTaskList();
    var section = taskList.getSections().getFirst();

    assertThat(TaskListTab.values(taskList,
        List.of(new SectionStatus(section, TaskStatus.AVAILABLE, "aboutPage"))))
        .containsEntry("makeClaimTaskListStarted", "No");
    assertThat(TaskListTab.values(taskList,
        List.of(new SectionStatus(section, TaskStatus.IN_PROGRESS, "aboutPage"))))
        .containsEntry("makeClaimTaskListStarted", "Yes");
    assertThat(ImmutableSet.copyOf(TaskListTab.values(taskList, List.of()).keySet()))
        .contains("makeClaimTaskListStarted");
  }

  @Test
  public void badArgumentsAreRefusedWithAClearMessage() {
    assertThatThrownBy(() -> new TaskListBuilder().summaryPage(null, "Label", "Intro"))
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("summaryPage: pageId must not be");
    assertThatThrownBy(() -> new TaskListBuilder().summaryPage("page", " ", "Intro"))
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("summaryPage: label must not be");
    assertThatThrownBy(() -> new TaskListBuilder().summaryPage("section", "page", "Label", null))
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("summaryPage: intro must not be");
    assertThatThrownBy(() -> new TaskListBuilder().startAgain("Link", null, "Warn", "Ask"))
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("startAgain: eventName must not be");
    assertThatThrownBy(() -> new TaskListBuilder().startAgain("Link", "Name", "Warn", ""))
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("startAgain: question must not be");
    assertThatThrownBy(() -> new TaskListBuilder().intro("a", "b", "c", null))
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("intro: resumeText must not be");
    assertThatThrownBy(() -> new TaskListBuilder().cancelLink("Cancel", " "))
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("cancelLink: href must not be");
  }

  @Test
  public void theSummaryPageIsShownOnlyWhileItsFieldHasAValue() throws Exception {
    var event = declare(t -> t.summaryPage("checkAnswers", "Check", "Check.")).build().getEvents()
        .get(TaskListFixtures.EVENT);
    String condition = event.getFields().getPageShowConditions().get("checkAnswers");
    var mapper = new com.fasterxml.jackson.databind.ObjectMapper();

    assertThat(condition).isEqualTo("makeClaimSummary=\"*\"");
    assertThat(ShowConditionEvaluator.isVisible(condition, mapper.readTree("{}"))).isFalse();
    assertThat(ShowConditionEvaluator.isVisible(condition, mapper.readTree("{\"makeClaimSummary\":\"<div></div>\"}")))
        .isTrue();
  }

  @Test
  public void aGeneratedFieldThatClashesWithAFieldAnotherEventDeclaresIsRefused() {
    for (String id : List.of("makeClaimSummaryIntro", "makeClaimSummaryAnswers", "makeClaimStartAgainWarning",
        "makeClaimStartAgainConfirm", "makeClaimTaskListStarted", "makeClaimSummary")) {
      var builder = declare(t -> t.summaryPage("checkAnswers", "Check", "Check.")
          .startAgain("Start again", "Start again", "Warn", "Ask?").intro("a", "b", "c", "d"));
      builder.event("other").forState(State.Open).name("Other").grant(Permission.CRU, UserRole.LOCAL_AUTHORITY)
          .fields().page("x").label(id, "A label");

      assertThatThrownBy(builder::build).as(id).isInstanceOf(IllegalStateException.class)
          .hasMessageContaining(id).hasMessageContaining("clashes with");
    }
  }

  @Test
  public void generatedFieldsOfTwoEventsWhoseIdsDifferOnlyByHyphensClash() {
    var builder = declare(t -> t.summaryPage("checkAnswers", "Check", "Check."));
    builder.decentralisedEvent("make-claim", event -> null, event -> event.caseData())
        .forStates(State.Open).name("Other").grant(Permission.CRU, UserRole.LOCAL_AUTHORITY)
        .taskList(t -> t.tab("nextSteps").summaryPage("p", "Check", "Check.").submitSection("s")).fields()
        .section("s", "S", section -> { }).page("a").mandatory(TaskListCase::getYourName);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("is also generated for event");
  }

  @Test
  public void aStartAgainEventIdLongerThanCcdAllowsIsRefused() {
    var builder = TaskListFixtures.newBuilder();
    String id = "an".repeat(34);
    builder.decentralisedEvent(id, event -> null, event -> event.caseData())
        .forStates(State.Open).name("Make").grant(Permission.CRU, UserRole.LOCAL_AUTHORITY)
        .taskList(t -> t.tab("nextSteps").startAgain("Start again", "Start again", "Warn", "Ask?")).fields()
        .section("s", "S", section -> { }).page("a").mandatory(TaskListCase::getYourName);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("longer than the 70 characters CCD allows an event ID");
  }

  private static int indexOf(List<TabField> fields, String id) {
    for (int index = 0; index < fields.size(); index++) {
      if (fields.get(index).getId().equals(id)) {
        return index;
      }
    }
    throw new AssertionError("No tab field " + id + " in " + fields.stream().map(TabField::getId).toList());
  }
}
