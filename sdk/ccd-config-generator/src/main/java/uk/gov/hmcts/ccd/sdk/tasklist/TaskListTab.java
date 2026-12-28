package uk.gov.hmcts.ccd.sdk.tasklist;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import uk.gov.hmcts.ccd.sdk.api.Event;
import uk.gov.hmcts.ccd.sdk.api.Tab;
import uk.gov.hmcts.ccd.sdk.api.TabField;

/**
 * Draws a task list on a case tab from fixed labels, so that Manage Case can translate them: it only matches
 * definition text, and translates a label before it substitutes the values. Each section has a label for each
 * status, shown by a show condition on the section's status field, and its link takes the page to enter from the
 * section's entry page field. The runtime fills the fields in when the case is viewed.
 *
 * <p>The fields are named after the section ID, as {@link #statusField} and {@link #entryField} give. Their values
 * are the {@link TaskStatus} names and page IDs. Labels are one line each, as Manage Case's markdown handling
 * would otherwise break up the HTML.
 */
public final class TaskListTab {

  /** The length CCD allows a case field ID, which its case_field.reference column holds. */
  public static final int MAX_FIELD_ID_LENGTH = 70;

  public static final String NEVER_SHOW = "[STATE]=\"NEVER_SHOW\"";

  private static final String YES = "\"Yes\"";

  private TaskListTab() {
  }

  /**
   * The ID of the placeholder field that marks where an event's task list goes on a tab the service declared.
   */
  public static String markerFor(String eventId) {
    return "[TASK_LIST:" + eventId + "]";
  }

  public static boolean isMarker(String fieldId) {
    return fieldId.startsWith("[TASK_LIST:");
  }

  /**
   * Adds the task list's labels, and the fields their show conditions read, to {@code tab}, where the service
   * marked with {@code taskList(eventId)} on the tab, after its own fields otherwise.
   *
   * @return the fields added
   */
  public static <T> List<TabField> addTo(Tab<?, ?> tab, TaskList<T> taskList, String jurisdictionId,
                                         String caseTypeId) {
    List<TabField> fields = new ArrayList<>();
    fields.add(hidden(shownField(taskList)));
    if (declaresStarted(taskList)) {
      fields.add(hidden(startedField(taskList)));
    }
    for (TaskListSection<T> section : taskList.getSections()) {
      fields.add(hidden(statusField(section)));
      fields.add(hidden(entryField(section)));
    }
    String eventName = camelCase(taskList.getEventId());
    TaskListBuilder.Intro intro = taskList.getIntro();
    if (intro != null) {
      fields.add(label(labelId(eventName + "_introStart"), startedField(taskList) + "=\"No\"",
          heading(intro.startHeading(), intro.startText())));
      fields.add(label(labelId(eventName + "_introResume"), startedField(taskList) + "=\"Yes\"",
          heading(intro.resumeHeading(), intro.resumeText())));
    }

    List<TaskListSection<T>> sections = taskList.getSections();
    String lastGroup = null;
    for (int index = 0; index < sections.size(); index++) {
      TaskListSection<T> section = sections.get(index);
      if (section.getGroup() != null && !section.getGroup().equals(lastGroup)) {
        lastGroup = section.getGroup();
        fields.add(label(labelId(camelCase(section.getId()) + "_group"), anySectionApplies(sections, index, lastGroup),
            "<h2 class=\"govuk-heading-m\">" + Html.escape(lastGroup) + "</h2>"));
      }
      for (TaskStatus status : TaskStatus.values()) {
        fields.add(label(labelId(camelCase(section.getId()) + "_" + camelCase(
                status.name().toLowerCase().replace('_', '-'))),
            statusField(section) + "=\"" + status.name() + "\"",
            row(taskList, section, status, jurisdictionId, caseTypeId)));
      }
    }
    TaskListBuilder.StartAgain startAgain = taskList.getStartAgain();
    if (startAgain != null) {
      fields.add(label(startAgainLinkField(taskList), startedField(taskList) + "=\"Yes\"",
          link(eventPath(jurisdictionId, caseTypeId, startAgainEventId(taskList)), startAgain.linkText())));
    }
    TaskListBuilder.CancelLink cancel = taskList.getCancelLink();
    if (cancel != null) {
      fields.add(label(labelId(eventName + "_cancel"), shownCondition(taskList),
          link(cancel.href(), cancel.text())));
    }
    List<TabField> own = tab.getFields();
    int marker = IntStream.range(0, own.size()).filter(i -> own.get(i).getId().equals(markerFor(taskList.getEventId())))
        .findFirst().orElse(-1);
    if (marker >= 0) {
      own.remove(marker);
      own.addAll(marker, fields);
    } else {
      own.addAll(fields);
    }
    return fields;
  }

  /**
   * True when a section of the group has a status. The group runs from {@code first} to the next named group, as a
   * section with no group of its own belongs to the one before it: the status field of a section
   * that does not apply is left empty, and {@code "*"} matches any value.
   */
  private static <T> String anySectionApplies(List<TaskListSection<T>> sections, int first, String group) {
    List<String> conditions = new ArrayList<>();
    for (int index = first; index < sections.size() && belongsTo(group, sections.get(index)); index++) {
      conditions.add(statusField(sections.get(index)) + "=\"*\"");
    }
    return String.join(" OR ", conditions);
  }

  private static boolean belongsTo(String group, TaskListSection<?> section) {
    return section.getGroup() == null || group.equals(section.getGroup());
  }

  /**
   * The ID of the hidden tab that holds the event's fields whose values show conditions on other pages read.
   */
  public static String conditionsTabId(TaskList<?> taskList) {
    return camelCase(taskList.getEventId()) + "TaskListConditions";
  }

  /**
   * The event's fields whose values show conditions on other pages read, hidden. Manage Case reads a field's
   * condition against the case as viewed and the pages visited in the session, so it has these values only from a
   * tab when the user enters the event at a later page from the task list.
   */
  public static List<TabField> conditionFields(TaskList<?> taskList) {
    return taskList.getEventPages().otherPageConditionKeys().stream().map(TaskListTab::hidden).toList();
  }

  /**
   * The case fields the task list needs the definition to declare, with the type of each.
   */
  public static <T> Map<String, String> fieldTypes(TaskList<T> taskList) {
    Map<String, String> types = new LinkedHashMap<>();
    types.put(shownField(taskList), "YesOrNo");
    if (declaresStarted(taskList)) {
      types.put(startedField(taskList), "Text");
    }
    if (taskList.getSummaryPage() != null) {
      types.put(summaryField(taskList), "TextArea");
      types.put(summaryNotReadyField(taskList), "TextArea");
    }
    if (taskList.getStartAgain() != null) {
      types.put(startAgainConfirmField(taskList), "YesOrNo");
    }
    for (TaskListSection<T> section : taskList.getSections()) {
      types.put(statusField(section), "Text");
      types.put(entryField(section), "Text");
    }
    return types;
  }

  /**
   * The IDs of the case fields that the task lists of these events generate.
   */
  public static Set<String> generatedFieldIds(Collection<? extends Event<?, ?, ?>> events) {
    Set<String> ids = new HashSet<>();
    events.stream().filter(event -> event.getTaskList() != null)
        .forEach(event -> ids.addAll(fieldTypes(event.getTaskList()).keySet()));
    return ids;
  }

  /**
   * The values of the task list's fields for the sections that apply.
   */
  public static <T> Map<String, String> values(TaskList<T> taskList, List<SectionStatus<T>> statuses) {
    Map<String, String> values = new LinkedHashMap<>();
    values.put(shownField(taskList), "Yes");
    if (declaresStarted(taskList)) {
      boolean started = statuses.stream().anyMatch(
          status -> status.status() == TaskStatus.IN_PROGRESS || status.status() == TaskStatus.DONE);
      values.put(startedField(taskList), started ? "Yes" : "No");
    }
    for (SectionStatus<T> status : statuses) {
      values.put(statusField(status.section()), status.status().name());
      values.put(entryField(status.section()), status.entryPage());
    }
    return values;
  }

  public static String statusField(TaskListSection<?> section) {
    return camelCase(section.getId()) + "Status";
  }

  public static String entryField(TaskListSection<?> section) {
    return camelCase(section.getId()) + "EntryPage";
  }

  /**
   * The condition under which the task list is shown: the case view fills its shown field only for a case it applies
   * to.
   */
  public static String shownCondition(TaskList<?> taskList) {
    return shownField(taskList) + "=" + YES;
  }

  public static String shownField(TaskList<?> taskList) {
    return shownField(taskList.getEventId());
  }

  /**
   * The hidden field the case view fills while the task list of the event is shown.
   */
  public static String shownField(String eventId) {
    return camelCase(eventId) + "TaskListShown";
  }

  /**
   * The condition under which the task list of the event is not shown, for hiding wording that stands in for it,
   * such as an earlier next steps text.
   */
  public static String notShownCondition(String eventId) {
    return shownField(eventId) + "!=" + YES;
  }

  /**
   * Whether the tab words itself by whether the user has begun, which the started field decides.
   */
  private static boolean declaresStarted(TaskList<?> taskList) {
    return taskList.getIntro() != null || taskList.getStartAgain() != null;
  }

  /**
   * "Yes" once any section is In progress or Done, "No" before that, and empty while the task list is not shown. It
   * is a field of its own because a show condition naming every section could outgrow the 1000 characters CCD
   * allows one.
   */
  public static String startedField(TaskList<?> taskList) {
    return camelCase(taskList.getEventId()) + "TaskListStarted";
  }

  /**
   * The hidden field the summary page's label reads, which holds the rendered answers.
   */
  public static String summaryField(TaskList<?> taskList) {
    return camelCase(taskList.getEventId()) + "Summary";
  }

  /**
   * The hidden field the page shown instead of the summary page reads, which holds what to do instead while the
   * summary page's section is not available yet, and is empty otherwise.
   */
  public static String summaryNotReadyField(TaskList<?> taskList) {
    return camelCase(taskList.getEventId()) + "SummaryNotReady";
  }

  /**
   * The Yes or No field the start again event asks.
   */
  public static String startAgainConfirmField(TaskList<?> taskList) {
    return camelCase(taskList.getEventId()) + "StartAgainConfirm";
  }

  /**
   * The ID of the event the SDK generates for the start again link.
   */
  public static String startAgainEventId(TaskList<?> taskList) {
    return taskList.getEventId() + "StartAgain";
  }

  private static String eventPath(String jurisdictionId, String caseTypeId, String eventId) {
    return "/cases/case-details/" + jurisdictionId + "/" + caseTypeId + "/${[CASE_REFERENCE]}/trigger/" + eventId;
  }

  private static String link(String href, String text) {
    return "<p class=\"govuk-body govuk-!-font-size-19\"><a class=\"govuk-link govuk-link--no-visited-state\" href=\""
        + Html.escape(href) + "\">" + Html.escape(text) + "</a></p>";
  }

  private static String heading(String heading, String text) {
    return "<h2 class=\"govuk-heading-m\">" + Html.escape(heading) + "</h2><p class=\"govuk-body\">" + Html.escape(text)
        + "</p>";
  }

  /**
   * The link into the event at a page whose ID is given by {@code pageExpression}, which may be a field.
   */
  static String pagePath(String jurisdictionId, String caseTypeId, String eventId, String pageExpression) {
    return "/cases/case-details/" + jurisdictionId + "/" + caseTypeId + "/${[CASE_REFERENCE]}/trigger/" + eventId
        + "/" + eventId + pageExpression;
  }

  /**
   * The tab field that holds the link to the start again event.
   */
  public static String startAgainLinkField(TaskList<?> taskList) {
    return labelId(camelCase(taskList.getEventId()) + "_startAgain");
  }

  private static String labelId(String suffix) {
    return "taskList_" + suffix;
  }

  private static TabField hidden(String id) {
    return TabField.builder().id(id).showCondition(NEVER_SHOW).build();
  }

  private static TabField label(String id, String showCondition, String text) {
    return TabField.builder().id(id).showCondition(showCondition).label(text).build();
  }

  private static <T> String row(TaskList<T> taskList, TaskListSection<T> section, TaskStatus status,
                                String jurisdictionId, String caseTypeId) {
    String title = Html.escape(section.getTitle());
    String name = status.isLinked()
        ? "<a class=\"govuk-link govuk-!-font-size-19\" href=\""
            + pagePath(jurisdictionId, caseTypeId, taskList.getEventId(), "${" + entryField(section) + "}")
            + "\">" + title + "</a>"
        : "<div class=\"govuk-!-font-size-19\">" + title + "</div>";
    return "<dl class=\"govuk-summary-list govuk-summary-list--no-border govuk-!-margin-0\">"
        + "<div class=\"govuk-summary-list__row\">"
        + "<dt class=\"govuk-summary-list__key govuk-!-font-weight-regular govuk-!-width-three-quarters "
        + "govuk-!-padding-top-2 govuk-!-padding-bottom-2\">" + name + "</dt>"
        + "<dd class=\"govuk-summary-list__value govuk-!-text-align-right govuk-!-padding-top-2 "
        + "govuk-!-padding-bottom-2\"><strong class=\"govuk-tag govuk-tag--" + status.getTagColour() + "\">"
        + Html.escape(status.getLabel()) + "</strong></dd></div></dl>";
  }

  /**
   * CCD field IDs have no hyphens, so an ID such as {@code about-you} is {@code aboutYou}. Empty segments, as in
   * {@code make--claim}, are skipped.
   */
  static String camelCase(String id) {
    List<String> words = Arrays.stream(id.split("-")).filter(word -> !word.isEmpty()).toList();
    StringBuilder camel = new StringBuilder();
    for (String word : words) {
      camel.append(camel.isEmpty() ? word : Character.toUpperCase(word.charAt(0)) + word.substring(1));
    }
    return camel.toString();
  }
}
