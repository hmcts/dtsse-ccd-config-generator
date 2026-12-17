package uk.gov.hmcts.ccd.sdk.tasklist;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import uk.gov.hmcts.ccd.sdk.api.Field;
import uk.gov.hmcts.ccd.sdk.api.FieldCollection;

/**
 * Builds an event's task list from its declared sections, refusing a declaration that cannot work.
 */
public final class TaskListFactory {

  private static final Pattern SECTION_ID = Pattern.compile("[a-zA-Z][a-zA-Z0-9]*(-[a-zA-Z0-9]+)*");

  private TaskListFactory() {
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  public static <T> TaskList<T> create(String eventId, TaskListBuilder config, FieldCollection fields) {
    List<TaskListSection<T>> sections = (List) fields.getSections();
    String problem = "Event '%s' task list: ".formatted(eventId);

    if (config.getTabId() == null || config.getTabId().isBlank()) {
      throw new IllegalStateException(problem + "name the tab it is drawn on with tab(...)");
    }
    if (sections.isEmpty()) {
      throw new IllegalStateException(problem + "declare at least one section");
    }
    Set<String> known = new HashSet<>();
    Map<String, String> sectionOfFieldName = new HashMap<>();
    Map<String, String> sectionOfPage = new HashMap<>();
    for (TaskListSection<T> section : sections) {
      String id = section.getId();
      if (!SECTION_ID.matcher(id).matches()) {
        throw new IllegalStateException(problem + "section id '" + id + "' must be letters and digits");
      }
      if (!known.add(id)) {
        throw new IllegalStateException(problem + "section '" + id + "' is declared twice; the pages of a section"
            + " must be contiguous");
      }
      String clashing = sectionOfFieldName.put(TaskListTab.camelCase(id), id);
      if (clashing != null) {
        throw new IllegalStateException(problem + "sections '" + clashing + "' and '" + id + "' both name the case"
            + " fields '" + TaskListTab.camelCase(id) + "...'; section ids must differ once camel-cased");
      }
      if (section.getPageIds().isEmpty()) {
        throw new IllegalStateException(problem + "section '" + id + "' has no pages");
      }
      for (String pageId : section.getPageIds()) {
        String other = sectionOfPage.put(pageId, id);
        if (other != null) {
          throw new IllegalStateException(problem + "page '" + pageId + "' belongs to sections '" + other
              + "' and '" + id + "'");
        }
      }
      checkPagesBelong(problem, section);
      for (String required : section.getRequiredSectionIds()) {
        if (required.equals(id) || !known.contains(required)) {
          throw new IllegalStateException(problem + "section '" + id + "' requires '" + required
              + "', which is not declared earlier in the event");
        }
      }
    }
    if (config.getSubmitSectionId() != null && !known.contains(config.getSubmitSectionId())) {
      throw new IllegalStateException(problem + "the submit section '" + config.getSubmitSectionId()
          + "' is not a declared section");
    }
    for (Field.FieldBuilder builder : (List<Field.FieldBuilder>) fields.getFields()) {
      String page = builder.build().getPage();
      if (!sectionOfPage.containsKey(page)) {
        throw new IllegalStateException(problem + "page '" + page + "' is not in any section; every page of the"
            + " event must be declared after a section(...)");
      }
    }
    if (!fields.getPagesToMidEventUrl().isEmpty()) {
      throw new IllegalStateException(problem + "page '" + fields.getPagesToMidEventUrl().keySet().iterator().next()
          + "' has a mid-event callback URL, which bypasses the SDK so the page could never save progress; use a"
          + " mid-event handler instead");
    }
    for (String page : fields.getPagesToMidEvent().keySet()) {
      if (!sectionOfPage.containsKey(page)) {
        throw new IllegalStateException(problem + "page '" + page + "' is not in any section");
      }
    }
    checkGenerated(problem, config, known);
    checkShowConditions(problem, fields);
    return new TaskList<>(eventId, config, sections, () -> EventPages.from(fields));
  }

  private static void checkGenerated(String problem, TaskListBuilder config, Set<String> sections) {
    TaskListBuilder.SummaryPage summary = config.getSummaryPage();
    if (summary != null) {
      String sectionId = summary.sectionId() == null ? config.getSubmitSectionId() : summary.sectionId();
      if (sectionId == null || !sections.contains(sectionId)) {
        throw new IllegalStateException(problem + "the summary page opens section '" + sectionId + "', which is not"
            + " a declared section; name one or declare the submit section");
      }
      if (!GeneratedPages.PAGE_ID.matcher(String.valueOf(summary.pageId())).matches()
          || isBlank(summary.label()) || isBlank(summary.intro())) {
        throw new IllegalStateException(problem + "the summary page needs a page ID of letters, digits, hyphens and"
            + " underscores, a label and an intro");
      }
    }
    TaskListBuilder.StartAgain startAgain = config.getStartAgain();
    if (startAgain != null) {
      if (isBlank(startAgain.linkText()) || isBlank(startAgain.eventName()) || isBlank(startAgain.warning())
          || isBlank(startAgain.question())) {
        throw new IllegalStateException(problem + "start again needs link text, an event name, a warning and a"
            + " question");
      }
      if (startAgain.eventName().length() > GeneratedPages.MAX_EVENT_NAME_LENGTH) {
        throw new IllegalStateException(problem + "the start again event name '" + startAgain.eventName()
            + "' is longer than the " + GeneratedPages.MAX_EVENT_NAME_LENGTH + " characters CCD allows");
      }
    }
    TaskListBuilder.Intro intro = config.getIntro();
    if (intro != null && (isBlank(intro.startHeading()) || isBlank(intro.startText())
        || isBlank(intro.resumeHeading()) || isBlank(intro.resumeText()))) {
      throw new IllegalStateException(problem + "the intro needs a heading and text for each of its two states");
    }
    TaskListBuilder.CancelLink cancel = config.getCancelLink();
    if (cancel != null && (isBlank(cancel.text()) || isBlank(cancel.href()))) {
      throw new IllegalStateException(problem + "the cancel link needs text and a href");
    }
  }

  private static boolean isBlank(String text) {
    return text == null || text.isBlank();
  }

  private static <T> void checkPagesBelong(String problem, TaskListSection<T> section) {
    Set<String> declared = new HashSet<>(section.declaredCompletedBy());
    for (String page : declared) {
      if (!section.containsPage(page)) {
        throw new IllegalStateException(problem + "section '" + section.getId() + "' is completed by page '"
            + page + "', which is not one of its pages");
      }
    }
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  private static void checkShowConditions(String problem, FieldCollection fields) {
    fields.getPageShowConditions().forEach((page, condition) ->
        checkParsable(problem + "page '" + page + "' show condition", condition));
    List<FieldCollection> scopes = new ArrayList<>();
    scopes.add(fields);
    while (!scopes.isEmpty()) {
      FieldCollection scope = scopes.removeFirst();
      for (Field.FieldBuilder builder : (List<Field.FieldBuilder>) scope.getFields()) {
        Field field = builder.build();
        if (field.getShowCondition() != null && !TaskListTab.NEVER_SHOW.equals(field.getShowCondition())) {
          checkParsable(problem + "field '" + field.getId() + "' show condition", field.getShowCondition());
        }
      }
      for (FieldCollection.FieldCollectionBuilder nested
          : (List<FieldCollection.FieldCollectionBuilder>) scope.getComplexFields()) {
        scopes.add(nested.build());
      }
    }
  }

  private static void checkParsable(String what, String condition) {
    try {
      ShowConditionEvaluator.fieldReferences(condition);
    } catch (IllegalArgumentException e) {
      throw new IllegalStateException(what + " '" + condition + "' cannot be evaluated: " + e.getMessage(), e);
    }
  }
}
