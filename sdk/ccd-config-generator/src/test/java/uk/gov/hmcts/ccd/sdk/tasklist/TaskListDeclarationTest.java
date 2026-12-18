package uk.gov.hmcts.ccd.sdk.tasklist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import org.junit.Test;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.api.TabField;
import uk.gov.hmcts.ccd.sdk.api.callback.AboutToStartOrSubmitResponse;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;
import uk.gov.hmcts.reform.fpl.enums.State;
import uk.gov.hmcts.reform.fpl.enums.UserRole;

public class TaskListDeclarationTest {

  @Test
  public void declaresSectionsWithTheirPagesInOrder() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.threeSections(builder);

    var taskList = builder.build().getEvents().get(TaskListFixtures.EVENT).getTaskList();

    assertThat(taskList.getSections()).extracting(TaskListSection::getId)
        .containsExactly("aboutYou", "rent", "checkAndSubmit");
    assertThat(taskList.getSections().getFirst().getPageIds()).containsExactly("aboutPage", "defendantPage", "contactDetails");
    assertThat(taskList.getSubmitSectionId()).isEqualTo("checkAndSubmit");
    assertThat(taskList.getSections().get(1).getRequiredSectionIds()).containsExactly("aboutYou");
  }

  @Test
  public void entryPageDefaultsToTheFirstPageAndCompletedByToTheLast() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.threeSections(builder);

    var sections = builder.build().getEvents().get(TaskListFixtures.EVENT).getTaskList().getSections();

    assertThat(sections.get(1).entryPageFor(new TaskListCase())).isEqualTo("rentPage");
    assertThat(sections.get(1).completedByFor(new TaskListCase())).containsExactly("notesPage");
    assertThat(sections.getFirst().completedByFor(new TaskListCase())).containsExactly("contactDetails");
  }

  @Test
  public void everyPageGetsAMidEventCallbackThatSavesProgress() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.threeSections(builder);

    var fields = builder.build().getEvents().get(TaskListFixtures.EVENT).getFields();

    assertThat(fields.getPagesToMidEvent().keySet())
        .containsExactlyInAnyOrder("aboutPage", "defendantPage", "contactDetails", "rentPage", "notesPage",
            "sotPage");
  }

  @Test
  public void drawsTheTaskListOnItsTabWithALabelForEachStatusAndHiddenFields() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.threeSections(builder);

    ResolvedCCDConfig<TaskListCase, State, UserRole> config = builder.build();

    var tab = config.getTabs().stream().filter(candidate -> candidate.getTabID().equals("nextSteps")).findFirst()
        .orElseThrow();
    assertThat(tab.getLabelText()).isEqualTo("Next steps");
    List<TabField> fields = tab.getFields();
    assertThat(fields).extracting(TabField::getId).contains(
        "makeClaimTaskListShown", "aboutYouStatus", "aboutYouEntryPage", "checkAndSubmitStatus",
        "taskList_aboutYou_group", "taskList_checkAndSubmit_group");
    assertThat(fields.stream().filter(field -> field.getLabel() != null && field.getId().startsWith(
        "taskList_aboutYou_"))).hasSize(5);
    TabField doneRow = fields.stream().filter(field -> field.getId().equals("taskList_aboutYou_done"))
        .findFirst().orElseThrow();
    assertThat(doneRow.getShowCondition()).isEqualTo("aboutYouStatus=\"DONE\"");
    assertThat(doneRow.getLabel())
        .contains("/cases/case-details/TLJ/TL_CASE/${[CASE_REFERENCE]}/trigger/makeClaim/makeClaim${aboutYouEntryPage}")
        .contains("govuk-tag--green")
        .contains("About you");
    TabField waiting = fields.stream()
        .filter(field -> field.getId().equals("taskList_rent_notAvailableYet")).findFirst().orElseThrow();
    assertThat(waiting.getLabel()).doesNotContain("href");
  }

  @Test
  public void aGroupHeadingIsShownOnlyWhileASectionOfTheGroupHasAStatus() throws Exception {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")).fields()
        .section("first", "First", s -> s.group("Group")).page("p1").mandatory(TaskListCase::getCountry)
        .section("second", "Second", s -> s.group("Group").appliesWhen(data -> false))
        .page("p2").mandatory(TaskListCase::getYourName);

    var heading = builder.build().getTabs().getFirst().getFields().stream()
        .filter(field -> field.getId().equals("taskList_first_group")).findFirst().orElseThrow();

    var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    assertThat(heading.getShowCondition()).isEqualTo("firstStatus=\"*\" OR secondStatus=\"*\"");
    assertThat(ShowConditionEvaluator.evaluate(heading.getShowCondition(), mapper.readTree("{}"))).isFalse();
    assertThat(ShowConditionEvaluator.evaluate(heading.getShowCondition(),
        mapper.readTree("{\"secondStatus\":\"AVAILABLE\"}"))).isTrue();
  }

  @Test
  public void aTabTheSdkCreatesIsShownOnlyWhileATaskListIs() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.threeSections(builder);

    assertThat(builder.build().getTabs().getFirst().getShowCondition()).isEqualTo("makeClaimTaskListShown=\"Yes\"");
  }

  @Test
  public void aTabTheServiceDeclaredKeepsItsOwnShowCondition() {
    var builder = TaskListFixtures.newBuilder();
    builder.tab("nextSteps", "Next steps").field("country");
    TaskListFixtures.threeSections(builder);

    assertThat(builder.build().getTabs().getFirst().getShowCondition()).isNull();
  }

  @Test
  public void refusesAGeneratedFieldIdLongerThanCcdAllows() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")).fields()
        .section("a-section-with-a-very-long-id-that-goes-past-what-ccd-allows-a-field", "Long", s -> { })
        .page("p1").mandatory(TaskListCase::getCountry);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("is longer than the 70 characters CCD allows");
  }

  @Test
  public void aTypicalLongEventAndSectionStayWithinWhatCcdAllows() {
    var builder = TaskListFixtures.newBuilder();
    builder.decentralisedEvent("caseworker-create-possession-claim", event -> null, event -> event.caseData())
        .forStates(State.Open).name("Create").grant(uk.gov.hmcts.ccd.sdk.api.Permission.CRU, UserRole.LOCAL_AUTHORITY)
        .taskList(t -> t.tab("nextSteps")).fields()
        .section("claimantCircumstances", "Circumstances", s -> { }).page("p1").mandatory(TaskListCase::getCountry);

    assertThat(builder.build().getTabs().getFirst().getFields())
        .allSatisfy(field -> assertThat(field.getId().length()).isLessThanOrEqualTo(70));
  }

  @Test
  public void aTabTheSdkCreatesIsLimitedToTheRolesThatCanUseTheEvent() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.threeSections(builder);
    builder.build();
    var other = TaskListFixtures.newBuilder();
    TaskListFixtures.event(other).grantHistoryOnly(UserRole.HMCTS_ADMIN).taskList(t -> t.tab("nextSteps")).fields()
        .section("one", "One", s -> { }).page("p1").mandatory(TaskListCase::getCountry);

    var tab = other.build().getTabs().getFirst();
    assertThat(tab.getForRoles()).isEmpty();
    assertThat(tab.getReadRoles()).containsExactly(UserRole.LOCAL_AUTHORITY);
  }

  @Test
  public void aGroupHeadingCoversTheSectionsWithNoGroupOfTheirOwnThatFollow() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")).fields()
        .section("first", "First", s -> s.group("G")).page("p1").mandatory(TaskListCase::getCountry)
        .section("second", "Second", s -> { }).page("p2").mandatory(TaskListCase::getYourName)
        .section("third", "Third", s -> s.group("H")).page("p3").mandatory(TaskListCase::getNotes);

    var fields = builder.build().getTabs().getFirst().getFields();

    assertThat(fields.stream().filter(field -> field.getId().equals("taskList_first_group")).findFirst().orElseThrow()
        .getShowCondition()).isEqualTo("firstStatus=\"*\" OR secondStatus=\"*\"");
    assertThat(fields.stream().filter(field -> field.getId().equals("taskList_third_group")).findFirst().orElseThrow()
        .getShowCondition()).isEqualTo("thirdStatus=\"*\"");
  }

  @Test
  public void aMarkerOnATabTheServiceDeclaredPlacesTheTaskListThere() {
    var builder = TaskListFixtures.newBuilder();
    builder.tab("nextSteps", "Next steps").field("country").taskList("makeClaim").field("notes");
    TaskListFixtures.threeSections(builder);

    var ids = builder.build().getTabs().getFirst().getFields().stream().map(TabField::getId).toList();

    assertThat(ids.getFirst()).isEqualTo("country");
    assertThat(ids.getLast()).isEqualTo("notes");
    assertThat(ids).contains("makeClaimTaskListShown", "taskList_aboutYou_done").doesNotContain("[TASK_LIST:makeClaim]");
    assertThat(ids.indexOf("makeClaimTaskListShown")).isEqualTo(1);
  }

  @Test
  public void aMarkerForAnEventWithNoTaskListIsRefused() {
    var builder = TaskListFixtures.newBuilder();
    builder.tab("nextSteps", "Next steps").taskList("noSuchEvent");
    TaskListFixtures.threeSections(builder);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("[TASK_LIST:noSuchEvent]");
  }

  @Test
  public void addsToATabTheServiceDeclared() {
    var builder = TaskListFixtures.newBuilder();
    builder.tab("nextSteps", "Next steps").field("country");
    TaskListFixtures.threeSections(builder);

    var tabs = builder.build().getTabs();

    assertThat(tabs.stream().filter(tab -> tab.getTabID().equals("nextSteps"))).hasSize(1);
    assertThat(tabs.getFirst().getFields().getFirst().getId()).isEqualTo("country");
    assertThat(tabs.getFirst().getFields()).hasSizeGreaterThan(10);
  }

  @Test
  public void refusesPagesOutsideAnySection() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")).fields()
        .page("loose").mandatory(TaskListCase::getCountry)
        .section("aboutYou", "About you", s -> { })
        .page("aboutPage").mandatory(TaskListCase::getYourName);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("page 'loose' is not in any section");
  }

  @Test
  public void refusesNonContiguousSections() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")).fields()
        .section("a", "A", s -> { }).page("p1").mandatory(TaskListCase::getCountry)
        .section("b", "B", s -> { }).page("p2").mandatory(TaskListCase::getYourName)
        .section("a", "A", s -> { }).page("p3").mandatory(TaskListCase::getNotes);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("section 'a' is declared twice");
  }

  @Test
  public void refusesAPageInTwoSections() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")).fields()
        .section("a", "A", s -> { }).page("p1").mandatory(TaskListCase::getCountry)
        .section("b", "B", s -> { }).page("p1").mandatory(TaskListCase::getYourName);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("page 'p1' belongs to sections 'a' and 'b'");
  }

  @Test
  public void refusesCompletingPagesThatAreNotInTheSection() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")).fields()
        .section("a", "A", s -> s.completedBy("elsewhere")).page("p1").mandatory(TaskListCase::getCountry);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("completed by page 'elsewhere', which is not one of its pages");
  }

  @Test
  public void refusesPossibleCompletingPagesThatAreNotInTheSection() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")).fields()
        .section("a", "A", s -> s.completedBy(data -> Set.of("p1")).possibleCompletedBy("p1", "nope"))
        .page("p1").mandatory(TaskListCase::getCountry);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("page 'nope'");
  }

  @Test
  public void refusesRequiringALaterOrUnknownSection() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")).fields()
        .section("a", "A", s -> s.requires("b")).page("p1").mandatory(TaskListCase::getCountry)
        .section("b", "B", s -> { }).page("p2").mandatory(TaskListCase::getYourName);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("requires 'b', which is not declared earlier");
  }

  @Test
  public void refusesAnUnknownSubmitSection() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps").submitSection("zzz")).fields()
        .section("a", "A", s -> { }).page("p1").mandatory(TaskListCase::getCountry);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("submit section 'zzz'");
  }

  @Test
  public void refusesSectionsWithoutATaskList() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).fields()
        .section("a", "A", s -> { }).page("p1").mandatory(TaskListCase::getCountry);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("declares sections but no taskList");
  }

  @Test
  public void refusesAPageShowConditionTheEvaluatorCannotParse() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")).fields()
        .section("a", "A", s -> { }).page("p1").showCondition("country ~ \"x\"").mandatory(TaskListCase::getCountry);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("page 'p1' show condition")
        .hasMessageContaining("cannot be evaluated");
  }

  @Test
  public void refusesAFieldShowConditionTheEvaluatorCannotParse() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")).fields()
        .section("a", "A", s -> { }).page("p1")
        .mandatory(TaskListCase::getCountry).fieldShowCondition("country is \"x\"");

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("field 'country' show condition");
  }

  @Test
  public void refusesAFieldShowConditionInsideANestedComplex() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")).fields()
        .section("a", "A", s -> { }).page("p1")
        .complex(TaskListCase::getDefendant)
          .complex(TaskListCase.Person::getContact)
            .mandatory(TaskListCase.Contact::getPhone).fieldShowCondition("phone ?? 1");

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("field 'phone' show condition");
  }

  @Test
  public void refusesTwoTaskListEventsSharingASectionId() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.threeSections(builder);
    builder.decentralisedEvent("other", event -> null, event -> event.caseData())
        .forStates(State.Open).name("Other").grant(uk.gov.hmcts.ccd.sdk.api.Permission.CRU, UserRole.LOCAL_AUTHORITY)
        .taskList(t -> t.tab("nextSteps")).fields()
        .section("aboutYou", "About", s -> { }).page("p9").mandatory(TaskListCase::getNotes);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Task list field 'aboutYouStatus' of event 'other' is also generated for event 'makeClaim'");
  }

  @Test
  public void refusesSectionIdsOfOneEventThatClashAfterCamelCasing() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")).fields()
        .section("about-you", "About", s -> { }).page("p1").mandatory(TaskListCase::getCountry)
        .section("aboutYou", "About again", s -> { }).page("p2").mandatory(TaskListCase::getYourName);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("sections 'about-you' and 'aboutYou'")
        .hasMessageContaining("camel-cased");
  }

  @Test
  public void refusesGeneratedFieldIdsThatClashAfterCamelCasing() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")).fields()
        .section("about-you", "About", s -> { }).page("p1").mandatory(TaskListCase::getCountry);
    builder.decentralisedEvent("other", event -> null, event -> event.caseData())
        .forStates(State.Open).name("Other").grant(uk.gov.hmcts.ccd.sdk.api.Permission.CRU, UserRole.LOCAL_AUTHORITY)
        .taskList(t -> t.tab("nextSteps")).fields()
        .section("aboutYou", "About", s -> { }).page("p2").mandatory(TaskListCase::getNotes);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Task list field 'aboutYouStatus'");
  }

  @Test
  public void refusesGeneratedFieldIdsThatClashWithACaseField() {
    var builder = TaskListFixtures.newBuilder();
    builder.decentralisedEvent("other", event -> null, event -> event.caseData())
        .forStates(State.Open).name("Other").grant(uk.gov.hmcts.ccd.sdk.api.Permission.CRU, UserRole.LOCAL_AUTHORITY)
        .taskList(t -> t.tab("nextSteps")).fields()
        .section("derived", "Derived", s -> { }).page("p2").mandatory(TaskListCase::getNotes)
        .label("derivedStatus", "A field of the service's own");

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Task list field 'derivedStatus'")
        .hasMessageContaining("clashes with a case field");
  }

  @Test
  public void refusesAMidEventCallbackUrlOnAPageOfATaskListEvent() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")).fields()
        .section("a", "A", s -> { })
        .page("p1", "/service/mid-event").mandatory(TaskListCase::getCountry);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("page 'p1' has a mid-event callback URL");
  }

  @Test
  public void refusesATaskListOnAnEventThatIsNotDecentralised() {
    var builder = TaskListFixtures.newBuilder();
    builder.event("classic").forStates(State.Open).name("Classic")
        .grant(uk.gov.hmcts.ccd.sdk.api.Permission.CRU, UserRole.LOCAL_AUTHORITY)
        .taskList(t -> t.tab("nextSteps")).fields()
        .section("a", "A", s -> { }).page("p1").mandatory(TaskListCase::getCountry);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Event 'classic' declares a taskList(...) but is not a decentralised event");
  }

  @Test
  public void aTaskListEventWithoutAStartHandlerGetsOneThatReturnsTheCase() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.threeSections(builder);

    assertThat(builder.build().getEvents().get(TaskListFixtures.EVENT).hasStartHandler()).isTrue();
  }

  @Test
  public void anExplicitStartHandlerIsKeptWhetherDeclaredBeforeOrAfterTheTaskList() {
    var before = new TaskListCase();
    var after = new TaskListCase();
    var builder = TaskListFixtures.newBuilder();
    builder.decentralisedEvent("declaredFirst", event -> null, event -> before)
        .forStates(State.Open).name("First").grant(uk.gov.hmcts.ccd.sdk.api.Permission.CRU, UserRole.LOCAL_AUTHORITY)
        .taskList(t -> t.tab("tabOne")).fields()
        .section("one", "One", s -> { }).page("p1").mandatory(TaskListCase::getCountry);
    builder.decentralisedEvent("declaredLater", event -> null)
        .forStates(State.Open).name("Later").grant(uk.gov.hmcts.ccd.sdk.api.Permission.CRU, UserRole.LOCAL_AUTHORITY)
        .taskList(t -> t.tab("tabTwo"))
        .startHandler(event -> after).fields()
        .section("two", "Two", s -> { }).page("p2").mandatory(TaskListCase::getNotes);

    var events = builder.build().getEvents();

    assertThat(events.get("declaredFirst").getStartHandler().start(null)).isSameAs(before);
    assertThat(events.get("declaredLater").getStartHandler().start(null)).isSameAs(after);
  }
  @Test
  public void anEventWithAnAboutToStartCallbackKeepsItInsteadOfTheDefaultStartHandler() {
    var withoutCallback = TaskListFixtures.newBuilder();
    withoutCallback.decentralisedEvent(TaskListFixtures.EVENT, event -> SubmitResponse.<State>defaultResponse())
        .forStates(State.Open).name("Make a claim").taskList(t -> t.tab("nextSteps")).fields()
        .section("a", "A", s -> { }).page("p1").mandatory(TaskListCase::getCountry);
    var withCallback = TaskListFixtures.newBuilder();
    withCallback.decentralisedEvent(TaskListFixtures.EVENT, event -> SubmitResponse.<State>defaultResponse())
        .forStates(State.Open).name("Make a claim")
        .aboutToStartCallback(details -> AboutToStartOrSubmitResponse.<TaskListCase, State>builder()
            .data(details.getData()).build())
        .taskList(t -> t.tab("nextSteps")).fields()
        .section("a", "A", s -> { }).page("p1").mandatory(TaskListCase::getCountry);

    assertThat(withoutCallback.build().getEvents().get(TaskListFixtures.EVENT).hasStartHandler()).isTrue();
    var event = withCallback.build().getEvents().get(TaskListFixtures.EVENT);
    assertThat(event.hasStartHandler()).isFalse();
    assertThat(event.getAboutToStartCallback()).isNotNull();
  }
  @Test
  public void refusesAnAboutToStartCallbackUrl() {
    var builder = TaskListFixtures.newBuilder();
    builder.decentralisedEvent(TaskListFixtures.EVENT, event -> SubmitResponse.<State>defaultResponse())
        .forStates(State.Open).name("Make a claim").aboutToStartCallback("http://service/start")
        .taskList(t -> t.tab("nextSteps")).fields().section("a", "A", s -> { }).page("p1").mandatory(TaskListCase::getCountry);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("about-to-start callback URL");
  }

  @Test
  public void refusesATaskListOnAnEventThatCreatesTheCase() {
    var builder = TaskListFixtures.newBuilder();
    builder.decentralisedEvent("create", event -> SubmitResponse.<State>defaultResponse())
        .forStateTransition(java.util.EnumSet.noneOf(State.class), State.Open).name("Create")
        .taskList(t -> t.tab("nextSteps")).fields()
        .section("a", "A", s -> { }).page("p1").mandatory(TaskListCase::getCountry);

    assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("creates the case");
  }

  @Test
  public void anEventIdWithAnEmptyHyphenSegmentStillGivesGeneratedFieldIds() {
    var builder = TaskListFixtures.newBuilder();
    builder.decentralisedEvent("make--claim", event -> null, event -> event.caseData())
        .forStates(State.Open).name("Make").grant(uk.gov.hmcts.ccd.sdk.api.Permission.CRU, UserRole.LOCAL_AUTHORITY)
        .taskList(t -> t.tab("nextSteps")).fields()
        .section("one", "One", s -> { }).page("p1").mandatory(TaskListCase::getCountry);

    assertThat(builder.build().getTabs().getFirst().getFields()).extracting(TabField::getId)
        .contains("makeClaimTaskListShown");
  }
}
