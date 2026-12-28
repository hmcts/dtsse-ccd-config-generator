package uk.gov.hmcts.ccd.sdk.tasklist;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import uk.gov.hmcts.ccd.sdk.api.DisplayContext;
import uk.gov.hmcts.ccd.sdk.api.Event;
import uk.gov.hmcts.ccd.sdk.api.Field;
import uk.gov.hmcts.ccd.sdk.api.FieldCollection;
import uk.gov.hmcts.ccd.sdk.api.HasRole;
import uk.gov.hmcts.ccd.sdk.api.Permission;
import uk.gov.hmcts.ccd.sdk.api.PropertyUtils;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;

/**
 * The pages and event the SDK adds to a task list event when the service opts into a summary page or start again.
 */
@Slf4j
public final class GeneratedPages {

  public static final Pattern PAGE_ID = Pattern.compile("[a-zA-Z][a-zA-Z0-9_-]*");

  /** The length CCD allows an event name. */
  public static final int MAX_EVENT_NAME_LENGTH = 30;

  /** The title of the page shown in place of the summary page while its section is not available yet. */
  public static final String NOT_READY_TITLE = "Complete the other sections first";

  /** The ID of the page of the start again event. */
  public static final String START_AGAIN_PAGE = "startAgain";

  /** The error a start again submitted for a user the task list is not used for returns. */
  public static final String NOT_AVAILABLE = "You cannot start this again";

  private GeneratedPages() {
  }

  public static String summaryIntroLabel(String eventId) {
    return TaskListTab.camelCase(eventId) + "SummaryIntro";
  }

  public static String summaryAnswersLabel(String eventId) {
    return TaskListTab.camelCase(eventId) + "SummaryAnswers";
  }

  public static String summaryNotReadyLabel(String eventId) {
    return TaskListTab.camelCase(eventId) + "SummaryNotReadyText";
  }

  /**
   * The page shown in place of the summary page while its section is not available yet.
   */
  public static String summaryNotReadyPage(TaskListBuilder.SummaryPage summary) {
    return summary.pageId() + "NotReady";
  }

  public static String startAgainWarningLabel(String eventId) {
    return TaskListTab.camelCase(eventId) + "StartAgainWarning";
  }

  /**
   * Adds the summary page as the first page of its section, shifting the display order of the pages after it. The
   * page holds the hidden field the runtime fills with the rendered answers, a label for the intro and a label that
   * shows the field. Does nothing when the event declares no summary page or its section is not declared, which the
   * task list factory then refuses.
   *
   * <p>The page after it is shown in its place while its section is not available yet. Manage Case cannot be sent
   * elsewhere by a callback, so a user who continues from the last section they can answer reaches this page, which
   * links back to the task list, rather than the summary of a section they cannot start. The runtime fills one field
   * or the other, and each page is shown only while its field has a value.
   */
  @SuppressWarnings({"rawtypes", "unchecked"})
  public static void addSummaryPage(String eventId, TaskListBuilder config, FieldCollection fields,
                                    FieldCollection.FieldCollectionBuilder parent) {
    TaskListBuilder.SummaryPage summary = config.getSummaryPage();
    if (summary == null) {
      return;
    }
    String sectionId = config.getSummarySectionId();
    TaskListSection<?> section = fields.getSections().stream().filter(candidate -> candidate.getId().equals(sectionId))
        .findFirst().orElse(null);
    if (section == null || section.getPageIds().isEmpty()) {
      return;
    }
    String problem = "Event '%s' task list: ".formatted(eventId);
    String pageId = summary.pageId();
    String notReadyPageId = summaryNotReadyPage(summary);
    for (String generated : List.of(pageId, notReadyPageId)) {
      boolean taken = ((List<Field.FieldBuilder>) fields.getFields()).stream()
          .anyMatch(builder -> generated.equals(builder.build().getPage()))
          || fields.getSections().stream().anyMatch(declared -> declared.containsPage(generated));
      if (taken) {
        throw new IllegalStateException(problem + "the summary page '" + pageId + "' "
            + (generated.equals(pageId) ? "is also a page the event declares"
                : "generates the page '" + generated + "', which is also a page the event declares")
            + "; choose another page ID");
      }
    }

    List<Field.FieldBuilder> existing = fields.getFields();
    int insertAt = existing.size();
    int order = existing.stream().mapToInt(builder -> builder.build().getPageDisplayOrder()).max().orElse(0) + 1;
    for (String page : section.getPageIds()) {
      int first = firstIndexOnPage(existing, page);
      if (first >= 0) {
        insertAt = first;
        order = existing.get(first).build().getPageDisplayOrder();
        break;
      }
    }
    for (Field.FieldBuilder builder : existing) {
      int current = builder.build().getPageDisplayOrder();
      if (current >= order) {
        builder.pageDisplayOrder(current + 2);
      }
    }

    String camel = TaskListTab.camelCase(eventId);
    List<Field.FieldBuilder> added = new ArrayList<>();
    added.add(Field.FieldBuilder.builder(null, parent, camel + "Summary")
        .context(DisplayContext.ReadOnly)
        .showCondition(TaskListTab.NEVER_SHOW)
        .retainHiddenValue(true));
    added.add(label(parent, summaryIntroLabel(eventId),
        "<p class=\"govuk-body\">" + Html.escape(summary.intro()) + "</p>"));
    added.add(label(parent, summaryAnswersLabel(eventId), "${" + camel + "Summary}"));
    int position = 1;
    for (Field.FieldBuilder builder : added) {
      builder.page(pageId).pageDisplayOrder(order).pageFieldDisplayOrder(position).fieldDisplayOrder(position)
          .showSummary(false);
      position++;
    }
    String notReadyField = camel + "SummaryNotReady";
    List<Field.FieldBuilder> notReady = new ArrayList<>();
    notReady.add(Field.FieldBuilder.builder(null, parent, notReadyField)
        .context(DisplayContext.ReadOnly)
        .showCondition(TaskListTab.NEVER_SHOW)
        .retainHiddenValue(true));
    notReady.add(label(parent, summaryNotReadyLabel(eventId), "${" + notReadyField + "}"));
    position = 1;
    for (Field.FieldBuilder builder : notReady) {
      builder.page(notReadyPageId).pageDisplayOrder(order + 1).pageFieldDisplayOrder(position)
          .fieldDisplayOrder(position).showSummary(false);
      position++;
    }
    added.addAll(notReady);
    existing.addAll(insertAt, added);
    fields.getExplicitFields().addAll(List.of(added.get(1), added.get(2), notReady.get(1)));
    section.prependPage(notReadyPageId);
    section.prependPage(pageId);
    fields.getPageLabels().put(pageId, summary.label());
    fields.getPageLabels().put(notReadyPageId, NOT_READY_TITLE);
    // Only while the summary has been filled, so the page is not shown, empty, when the runtime does not fill it.
    fields.getPageShowConditions().put(pageId, camel + "Summary=\"*\"");
    fields.getPageShowConditions().put(notReadyPageId, notReadyField + "=\"*\"");
  }

  /**
   * The event the start again link goes to: a decentralised event for the task list event's states and roles, hidden
   * from the next step list, with one page that asks whether to delete the answers. Its submission is handled by the
   * runtime, which empties the task list draft on a Yes.
   */
  @SuppressWarnings({"rawtypes", "unchecked"})
  public static <T, R extends HasRole, S> Event<T, R, S> startAgainEvent(
      Event<T, R, S> source, TaskList<T> taskList, Class<?> dataClass, PropertyUtils propertyUtils) {
    TaskListBuilder.StartAgain startAgain = taskList.getStartAgain();
    String eventId = TaskListTab.startAgainEventId(taskList);
    Event.EventBuilder<T, R, S> builder = Event.EventBuilder.builder(eventId, dataClass, propertyUtils,
        source.getPreState(), source.getPreState());
    String confirmField = TaskListTab.startAgainConfirmField(taskList);
    String taskListEventId = taskList.getEventId();
    builder.generatedSubmitHandler(Set.of(confirmField), (event, generated) -> {
      JsonNode answer = generated == null ? null : generated.ownFields().get(confirmField);
      if (answer != null && "Yes".equalsIgnoreCase(answer.asText())) {
        long caseReference = event.caseReference();
        if (!generated.access().allows(caseReference, taskListEventId)) {
          return SubmitResponse.<S>builder().errors(List.of(NOT_AVAILABLE)).build();
        }
        generated.resetter().reset(caseReference, taskListEventId);
      }
      return SubmitResponse.<S>defaultResponse();
    });
    builder.name(startAgain.eventName());
    if (startAgain.endButtonLabel() != null) {
      builder.endButtonLabel(startAgain.endButtonLabel());
    }
    builder.showCondition(TaskListTab.NEVER_SHOW);
    Set<String> canStartAgain = canStartAgain(source, taskList);
    source.getGrants().asMap().forEach((role, permissions) -> {
      if (canStartAgain.contains(role.getRole())) {
        builder.grant((Set<Permission>) Set.copyOf(permissions), role);
      }
    });
    FieldCollection.FieldCollectionBuilder fields = builder.fields();
    fields.page(START_AGAIN_PAGE).pageLabel(startAgain.eventName());
    fields.label(startAgainWarningLabel(taskList.getEventId()),
        "<p class=\"govuk-body\">" + Html.escape(startAgain.warning()) + "</p>");
    Event<T, R, S> event = builder.doBuild();
    event.getFields().getFields().add(Field.FieldBuilder.builder(null, fields,
            TaskListTab.startAgainConfirmField(taskList))
        .context(DisplayContext.Mandatory)
        .caseEventFieldLabel(startAgain.question())
        .page(START_AGAIN_PAGE)
        .pageDisplayOrder(1)
        .pageFieldDisplayOrder(2)
        .fieldDisplayOrder(2)
        .showSummary(false));
    return event;
  }

  /**
   * The roles that can start again: those the service names with startAgainRoles, otherwise every role of the task
   * list event that is not history-only. Either way a role needs a grant that includes C on the event, which is what
   * CCD asks to trigger it, and the same set is who is granted the event and who reads the link to it.
   */
  private static Set<String> canStartAgain(Event<?, ?, ?> source, TaskList<?> taskList) {
    Set<String> eligible = source.getGrants().asMap().entrySet().stream()
        .filter(entry -> !source.getHistoryOnlyRoles().contains(entry.getKey().getRole())
            && entry.getValue().contains(Permission.C))
        .map(entry -> entry.getKey().getRole()).collect(Collectors.toSet());
    Set<String> named = taskList.getStartAgainRoles();
    for (String role : named) {
      if (!eligible.contains(role)) {
        throw new IllegalStateException("Event '%s' task list: startAgainRoles names '%s', which does not have a"
            .formatted(source.getId(), role) + " grant that includes C on the event, or has it as history-only");
      }
    }
    if (eligible.isEmpty()) {
      throw new IllegalStateException("Event '%s' task list: startAgain is set but no role of the event can start"
          .formatted(source.getId()) + " again; one needs a grant that includes C and must not be history-only");
    }
    return named.isEmpty() ? eligible : named;
  }

  @SuppressWarnings({"rawtypes", "unchecked"})
  private static Field.FieldBuilder label(FieldCollection.FieldCollectionBuilder parent, String id, String text) {
    return Field.FieldBuilder.builder(null, parent, id).context(DisplayContext.ReadOnly).label(text).immutable();
  }

  @SuppressWarnings("rawtypes")
  private static int firstIndexOnPage(List<Field.FieldBuilder> fields, String page) {
    for (int index = 0; index < fields.size(); index++) {
      if (page.equals(fields.get(index).build().getPage())) {
        return index;
      }
    }
    return -1;
  }
}
