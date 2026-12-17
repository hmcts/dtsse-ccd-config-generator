package uk.gov.hmcts.ccd.sdk.tasklist;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Before;
import org.junit.Test;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskList.QuestionProgress;

public class TaskListTest {

  private record Claim(String country, boolean hasRent) {
  }

  private static final QuestionProgress NONE = new QuestionProgress(2, 0);
  private static final QuestionProgress SOME = new QuestionProgress(2, 1);
  private static final QuestionProgress ALL = new QuestionProgress(2, 2);

  private TaskList<Claim> underTest;
  private final Map<String, QuestionProgress> progress = new HashMap<>();

  @Before
  public void setUp() {
    TaskListSection<Claim> about = TaskListSection.<Claim>builder("about", "About you")
        .entryPage(claim -> "Wales".equals(claim.country()) ? "aboutWales" : "aboutEngland")
        .completedBy("aboutLast")
        .build();
    about.addPage("aboutEngland");
    about.addPage("aboutWales");
    about.addPage("aboutLast");
    TaskListSection<Claim> rent = TaskListSection.<Claim>builder("rent", "Rent")
        .appliesWhen(Claim::hasRent).requires("about").build();
    rent.addPage("rentFirst");
    rent.addPage("rentLast");
    TaskListSection<Claim> submit = TaskListSection.<Claim>builder("submit", "Submit").completedBy("sot").build();
    submit.addPage("sot");
    underTest = new TaskList<>("makeClaim", new TaskListBuilder().tab("tab").submitSection("submit"),
        List.of(about, rent, submit), () -> new EventPages(Map.of(), Map.of(), Map.of(), Map.of(), Set.of(), null));
  }

  private List<SectionStatus<Claim>> statusesOf(Claim claim, Set<String> saved) {
    return underTest.statuses(claim, saved, section -> progress.getOrDefault(section.getId(), NONE));
  }

  @Test
  public void sectionsAreAvailableWhenNothingIsAnswered() {
    assertThat(statusesOf(new Claim("England", true), Set.of())).extracting(SectionStatus::status)
        .containsExactly(TaskStatus.AVAILABLE, TaskStatus.NOT_AVAILABLE_YET, TaskStatus.NOT_AVAILABLE_YET);
  }

  @Test
  public void sectionIsInProgressWhenSomeQuestionsAreAnswered() {
    progress.put("about", SOME);

    assertThat(statusesOf(new Claim("England", true), Set.of()).getFirst().status())
        .isEqualTo(TaskStatus.IN_PROGRESS);
  }

  @Test
  public void sectionIsInProgressWhenEveryQuestionIsAnsweredButNotConfirmed() {
    progress.put("about", ALL);

    assertThat(statusesOf(new Claim("England", true), Set.of("aboutEngland")).getFirst().status())
        .isEqualTo(TaskStatus.IN_PROGRESS);
  }

  @Test
  public void sectionIsDoneWhenEveryQuestionIsAnsweredAndACompletingPageIsSaved() {
    progress.put("about", ALL);

    assertThat(statusesOf(new Claim("England", true), Set.of("aboutLast")).getFirst().status())
        .isEqualTo(TaskStatus.DONE);
  }

  @Test
  public void sectionRequiringAnotherOpensOnceItsQuestionsAreAnsweredWithoutConfirmation() {
    progress.put("about", ALL);

    assertThat(statusesOf(new Claim("England", true), Set.of()).get(1).status()).isEqualTo(TaskStatus.AVAILABLE);
  }

  @Test
  public void sectionThatDoesNotApplyIsLeftOut() {
    assertThat(statusesOf(new Claim("England", false), Set.of())).extracting(status -> status.section().getId())
        .containsExactly("about", "submit");
  }

  @Test
  public void submitSectionWaitsForEveryOtherSectionToBeDone() {
    progress.put("about", ALL);
    progress.put("rent", ALL);

    assertThat(statusesOf(new Claim("England", true), Set.of("aboutLast")).getLast().status())
        .isEqualTo(TaskStatus.NOT_AVAILABLE_YET);
    assertThat(statusesOf(new Claim("England", true), Set.of("aboutLast", "rentLast")).getLast().status())
        .isEqualTo(TaskStatus.AVAILABLE);
  }

  @Test
  public void entryPageFollowsTheEntryRule() {
    assertThat(statusesOf(new Claim("Wales", true), Set.of()).getFirst().entryPage()).isEqualTo("aboutWales");
    assertThat(statusesOf(new Claim("England", true), Set.of()).get(1).entryPage()).isEqualTo("rentFirst");
  }

  @Test
  public void tabValuesNameEachStatusAndEntryPage() {
    var values = TaskListTab.values(underTest, statusesOf(new Claim("Wales", false), Set.of()));

    assertThat(values).containsEntry("makeClaimTaskListShown", "Yes")
        .containsEntry("aboutStatus", "AVAILABLE").containsEntry("aboutEntryPage", "aboutWales")
        .containsEntry("submitStatus", "NOT_AVAILABLE_YET")
        .doesNotContainKey("rentStatus");
  }

  @Test
  public void theNotShownConditionNamesTheShownFieldOfTheEvent() {
    assertThat(TaskListTab.notShownCondition("resume-claim")).isEqualTo("resumeClaimTaskListShown!=\"Yes\"");
    assertThat(TaskListTab.shownField("makeClaim")).isEqualTo("makeClaimTaskListShown");
  }
}
