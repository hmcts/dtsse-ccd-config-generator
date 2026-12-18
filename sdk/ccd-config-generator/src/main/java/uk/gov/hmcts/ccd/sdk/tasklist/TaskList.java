package uk.gov.hmcts.ccd.sdk.tasklist;

import com.google.common.base.Suppliers;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The ordered sections of a multi-page event, and the rules for working out what each section's status is from the
 * current answers.
 *
 * @param <T> the case data the sections' rules are evaluated against
 */
public final class TaskList<T> {

  private final String eventId;
  private final String tabId;
  private final String tabLabel;
  private final String submitSectionId;
  private final String incompleteMessage;
  private final TaskListBuilder.SummaryPage summaryPage;
  private final String summaryUnavailable;
  private final TaskListBuilder.StartAgain startAgain;
  private final Set<String> startAgainRoles;
  private final TaskListBuilder.Intro intro;
  private final TaskListBuilder.CancelLink cancelLink;
  private final List<TaskListSection<T>> sections;
  private final Supplier<EventPages> eventPages;

  TaskList(String eventId, TaskListBuilder config, List<TaskListSection<T>> sections,
           Supplier<EventPages> eventPages) {
    this.eventId = eventId;
    this.tabId = config.getTabId();
    this.tabLabel = config.getTabLabel();
    this.submitSectionId = config.getSubmitSectionId();
    this.incompleteMessage = config.getIncompleteMessage();
    this.summaryPage = config.getSummaryPage() == null ? null : new TaskListBuilder.SummaryPage(
        config.getSummarySectionId(), config.getSummaryPage().pageId(), config.getSummaryPage().label(),
        config.getSummaryPage().intro());
    this.summaryUnavailable = config.getSummaryUnavailable();
    this.startAgain = config.getStartAgain();
    this.startAgainRoles = Set.copyOf(config.getStartAgainRoles());
    this.intro = config.getIntro();
    this.cancelLink = config.getCancelLink();
    this.sections = List.copyOf(sections);
    this.eventPages = Suppliers.memoize(eventPages::get);
  }

  public String getEventId() {
    return eventId;
  }

  public String getTabId() {
    return tabId;
  }

  public String getTabLabel() {
    return tabLabel;
  }

  /**
   * The section that submits the event, or null when the event declares none.
   */
  public String getSubmitSectionId() {
    return submitSectionId;
  }

  public String getIncompleteMessage() {
    return incompleteMessage;
  }

  /**
   * The page that lists every answer, or null when the event declares none. Its section is never null.
   */
  public TaskListBuilder.SummaryPage getSummaryPage() {
    return summaryPage;
  }

  /**
   * The HTML the summary page shows when the answers cannot be summarised, or null to hide the page.
   */
  public String getSummaryUnavailable() {
    return summaryUnavailable;
  }

  /**
   * The start again event, or null when the event declares none.
   */
  public TaskListBuilder.StartAgain getStartAgain() {
    return startAgain;
  }

  /**
   * The roles the start again event is limited to, or empty for the task list event's own.
   */
  public Set<String> getStartAgainRoles() {
    return startAgainRoles;
  }

  public TaskListBuilder.Intro getIntro() {
    return intro;
  }

  public TaskListBuilder.CancelLink getCancelLink() {
    return cancelLink;
  }

  public List<TaskListSection<T>> getSections() {
    return sections;
  }

  /**
   * What the event's pages ask for and when they are shown.
   */
  public EventPages getEventPages() {
    return eventPages.get();
  }

  private boolean isSummaryPage(String pageId) {
    return summaryPage != null && summaryPage.pageId().equals(pageId);
  }

  public boolean isSubmitSection(TaskListSection<T> section) {
    return section.getId().equals(submitSectionId);
  }

  /**
   * How many of a section's question pages are shown, and how many of those are answered.
   */
  public record QuestionProgress(int shown, int answered) {

    public boolean allAnswered() {
      return answered == shown;
    }
  }

  /**
   * Statuses of the sections that apply to {@code data}, in declared order, worked out from the current answers.
   * A section that requires named sections is Not available yet until each of them, where it applies, has all its
   * questions answered, or shows none, whether or not the user has confirmed it. The submit section waits for every
   * other section to be Done. Otherwise a section is Available while none of its questions is answered, In progress
   * once some are, or all are but the user has not confirmed it, and Done when all are answered and it is
   * confirmed.
   *
   * @param progress the answered questions of a section
   */
  public List<SectionStatus<T>> statuses(T data, Set<String> savedPageIds,
                                         Function<TaskListSection<T>, QuestionProgress> progress) {
    return statuses(data, savedPageIds, Set.of(), progress);
  }

  /**
   * As {@link #statuses(Object, Set, Function)}, where a section with no declared completing pages is completed by
   * its last page that is not in {@code hiddenPages}. A section whose pages are all hidden does not apply.
   */
  public List<SectionStatus<T>> statuses(T data, Set<String> savedPageIds, Set<String> hiddenPages,
                                         Function<TaskListSection<T>, QuestionProgress> progress) {
    return statuses(data, savedPageIds, hiddenPages, progress, null);
  }

  /**
   * As {@link #statuses(Object, Set, Set, Function)}, where a section with a question answered is entered at its
   * first shown question page that {@code answeredPage} does not accept, so a user who left it partway through
   * returns there. A section that opens with the summary page is always entered there.
   *
   * @param answeredPage whether a question page is answered, or null to enter every section at its entry page
   */
  public List<SectionStatus<T>> statuses(T data, Set<String> savedPageIds, Set<String> hiddenPages,
                                         Function<TaskListSection<T>, QuestionProgress> progress,
                                         Predicate<String> answeredPage) {
    List<TaskListSection<T>> applicable = sections.stream()
        .filter(section -> section.appliesTo(data))
        .filter(section -> section.getPageIds().stream().filter(page -> !isSummaryPage(page))
            .anyMatch(page -> !hiddenPages.contains(page)))
        .toList();
    Map<String, TaskStatus> resolved = new HashMap<>();

    return applicable.stream()
        .map(section -> new SectionStatus<>(
            section,
            statusOf(section, applicable, data, savedPageIds, hiddenPages, progress, resolved),
            entryPage(section, data, hiddenPages, progress, answeredPage)))
        .toList();
  }

  private String entryPage(TaskListSection<T> section, T data, Set<String> hiddenPages,
                           Function<TaskListSection<T>, QuestionProgress> progress, Predicate<String> answeredPage) {
    String entry = section.entryPageFor(data, hiddenPages);
    if (answeredPage == null || isSummaryPage(entry) || progress.apply(section).answered() == 0) {
      return entry;
    }
    EventPages pages = getEventPages();
    return section.resumePageFor(data, hiddenPages,
        page -> pages.isQuestionPage(page) && !answeredPage.test(page));
  }

  private TaskStatus statusOf(TaskListSection<T> section, List<TaskListSection<T>> applicable, T data,
                              Set<String> savedPageIds, Set<String> hiddenPages,
                              Function<TaskListSection<T>, QuestionProgress> progress,
                              Map<String, TaskStatus> resolved) {
    TaskStatus known = resolved.get(section.getId());
    if (known != null) {
      return known;
    }
    boolean submit = isSubmitSection(section);
    boolean prerequisitesDone = applicable.stream()
        .filter(other -> other != section)
        .filter(other -> submit || section.getRequiredSectionIds().contains(other.getId()))
        .allMatch(other -> submit
            ? statusOf(other, applicable, data, savedPageIds, hiddenPages, progress, resolved) == TaskStatus.DONE
            : progress.apply(other).allAnswered());
    TaskStatus status = prerequisitesDone
        ? ownStatus(section, data, savedPageIds, hiddenPages, progress.apply(section))
        : TaskStatus.NOT_AVAILABLE_YET;
    resolved.put(section.getId(), status);
    return status;
  }

  private TaskStatus ownStatus(TaskListSection<T> section, T data, Set<String> savedPageIds,
                               Set<String> hiddenPages, QuestionProgress progress) {
    if (progress.allAnswered() && section.isConfirmed(data, savedPageIds, hiddenPages)) {
      return TaskStatus.DONE;
    }
    return progress.answered() > 0 ? TaskStatus.IN_PROGRESS : TaskStatus.AVAILABLE;
  }
}
