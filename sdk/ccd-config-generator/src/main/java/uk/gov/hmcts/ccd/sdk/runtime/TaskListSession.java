package uk.gov.hmcts.ccd.sdk.runtime;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.util.HtmlUtils;
import uk.gov.hmcts.ccd.sdk.api.CaseDetails;
import uk.gov.hmcts.ccd.sdk.api.callback.AboutToStartOrSubmitResponse;
import uk.gov.hmcts.ccd.sdk.api.callback.MidEvent;
import uk.gov.hmcts.ccd.sdk.tasklist.AnswerValues;
import uk.gov.hmcts.ccd.sdk.tasklist.EventPages;
import uk.gov.hmcts.ccd.sdk.tasklist.GeneratedPages;
import uk.gov.hmcts.ccd.sdk.tasklist.SectionStatus;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskList;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListDraftChanges;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListDraftStore;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListHooks;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListSection;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListSummaryRenderer;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListTab;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskStatus;

/**
 * Keeps a task list event's draft complete as the user moves between sections, and records which pages they have
 * saved, for one request on one case.
 *
 * <p>Manage Case removes the answers of pages the user has not visited in the current session, and of pages that
 * are hidden, before it sends a mid-event or submit payload. So a user who enters at a task list section sends none
 * of the earlier sections' answers. {@link #mergeSavedAnswers} puts the saved draft back underneath the payload,
 * without the answers of pages whose show condition is false, and without those of the page being continued, which
 * the payload alone answers. Reading never changes the draft, so a wrong guess about a show condition cannot delete
 * an answer from it. It can still leave an answer out of what a callback sees and of what is submitted.
 *
 * <p>{@link #saveAnswers} writes back only what changed, and records the saved page. It deletes from the draft only
 * what the page's own callback cleared, or what the user emptied on the page, and takes the affected pages out of
 * the saved pages.
 */
@Slf4j
@SuppressWarnings({"unchecked", "rawtypes"})
public final class TaskListSession {

  /**
   * The summary when nothing is answered, so the field always holds something for the label to show.
   */
  private static final int STACK_FRAMES_LOGGED = 5;

  private static final String EMPTY_SUMMARY = "<div></div>";

  private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([^}]+)}");

  private final long caseReference;
  private final String eventId;
  private final TaskList<Object> taskList;
  private final EventPages pages;
  private final TaskListHooks<Object> hooks;
  private final TaskListDraftStore store;
  private final Class<?> caseClass;
  private final ObjectMapper mapper;
  private final ObjectMapper snapshotMapper;
  private final ObjectMapper nullsMapper;
  private final JsonNode defaults;
  private final Map<String, String> metadata;
  private final TaskListSummaryRenderer summaryRenderer;
  private final Set<String> generatedKeys;
  private final String taskListPath;
  private JsonNode draftAtRead;
  private Optional<String> loadedDraft;

  TaskListSession(long caseReference, String eventId, TaskList<?> taskList, TaskListHooks<?> hooks,
                  TaskListDraftStore store, Class<?> caseClass, ObjectMapper mapper, ObjectMapper snapshotMapper,
                  ObjectMapper nullsMapper,
                  JsonNode defaults, Map<String, String> metadata, TaskListSummaryRenderer summaryRenderer,
                  String taskListPath) {
    this.caseReference = caseReference;
    this.eventId = eventId;
    this.taskList = (TaskList<Object>) taskList;
    this.pages = taskList.getEventPages();
    this.hooks = (TaskListHooks<Object>) hooks;
    this.store = store;
    this.caseClass = caseClass;
    this.mapper = mapper;
    this.snapshotMapper = snapshotMapper;
    this.nullsMapper = nullsMapper;
    this.defaults = defaults;
    this.metadata = metadata;
    this.summaryRenderer = summaryRenderer;
    this.generatedKeys = TaskListTab.fieldTypes(this.taskList).keySet();
    this.taskListPath = taskListPath;
  }

  public String eventId() {
    return eventId;
  }

  public TaskList<?> taskList() {
    return taskList;
  }

  /**
   * The case data with the saved draft merged in. Only the current page's own answers come from the payload,
   * which the user has just given; for every other answer the draft's value wins, as the payload holds the stored
   * case, which can be older. A key the user cannot answer, such as one a callback wrote, comes from the payload
   * when it has a value, as the stored case may have been updated by another event since; the draft supplies it
   * only when the payload has none. Outside the current page's answers an empty list, an empty object and a value
   * the case data type defaults to are not values of the payload's own: the payload is built from the typed case,
   * which fills them in for whatever it was not sent. Without a draft the payload is returned as it is.
   *
   * @param currentPageId the page being continued, or null
   */
  public Object mergeSavedAnswers(Object caseData, String currentPageId) {
    return merge(caseData, currentPageId, false);
  }

  /**
   * As {@link #mergeSavedAnswers}, for the data a submit acts on: nothing a hidden page owns is brought back,
   * including answers other pages' conditions refer to, which a mid-event keeps for routing. The payload's
   * own values for those keys, such as ones stored by an earlier save, are cleared as well.
   */
  public Object mergeForSubmit(Object caseData) {
    return merge(caseData, null, true);
  }

  private Object merge(Object caseData, String currentPageId, boolean forSubmit) {
    draftAtRead = null;
    loadedDraft = null;
    Optional<String> savedJson = loadDraft();
    if (savedJson.isEmpty()) {
      return caseData;
    }
    JsonNode saved = readTree(savedJson.get());
    ObjectNode merged = mergeDraft(saved, (ObjectNode) snapshot(caseData), currentPageId, forSubmit);
    // A field the payload holds as null was cleared, so it stays null instead of taking the initialiser's default.
    JsonNode withNulls = nullsMapper.valueToTree(caseData);
    withNulls.properties().forEach(entry -> {
      if (entry.getValue().isNull() && !merged.has(entry.getKey())) {
        merged.putNull(entry.getKey());
      }
    });
    draftAtRead = saved;
    return toCase(merged);
  }

  /**
   * The saved draft put underneath the payload, without the answers of pages that are hidden. A page hidden by an
   * answer another hidden page owned is hidden as well, so this runs until the hidden pages stop changing. The
   * stored case does not bring back a hidden page's answer either, so it is never written over the draft's.
   */
  private ObjectNode mergeDraft(JsonNode saved, ObjectNode snapshot, String currentPageId, boolean forSubmit) {
    ObjectNode draft = answersOf(saved);
    Set<String> currentKeys = pages.ownedKeys(currentPageId);
    pages.removeAnswers(draft, currentKeys);

    ObjectNode payload = withoutUnansweredDefaults(snapshot, pages.ownedKeys(currentPageId));
    draft.remove(draft.properties().stream().map(Map.Entry::getKey)
        .filter(key -> !pages.isAnswerKey(key) && payload.has(key)).toList());
    ObjectNode merged = mergeWithDerivedRouting(draft, payload, currentKeys);
    Set<String> except = currentPageId == null ? Set.of() : Set.of(currentPageId);
    Function<Set<String>, Set<String>> keysOf = forSubmit ? pages::ownedKeysOf : pages::answerKeysOf;
    Set<String> hiddenKeys = keysOf.apply(stableHiddenPages(merged, except, keysOf));
    if (!hiddenKeys.isEmpty()) {
      pages.removeAnswers(draft, hiddenKeys);
      pages.removeAnswers(payload, hiddenKeys);
      merged = mergeWithDerivedRouting(draft, payload, currentKeys);
    }
    return merged;
  }

  /**
   * The pages whose show condition is false once the answers of the pages hidden so far are taken away, so a page
   * that depends on an answer of a hidden page is hidden too. Each pass starts from the data as it was, so a page
   * hidden early whose answers made another page hidden is shown again if that is what the final set implies.
   */
  private Set<String> stableHiddenPages(JsonNode data, Set<String> except,
                                        Function<Set<String>, Set<String>> keysOf) {
    if (hasSummary()) {
      // Its condition reads the summary, which is filled as the page is reached and is not part of these answers.
      except = new HashSet<>(except);
      except.add(taskList.getSummaryPage().pageId());
    }
    Set<String> hidden = Set.of();
    for (int pass = 0; pass <= pageCount(); pass++) {
      ObjectNode probe = ((ObjectNode) data).deepCopy();
      pages.removeAnswers(probe, keysOf.apply(hidden));
      Set<String> now = pages.hiddenPages(withMetadata(probe), except);
      if (now.equals(hidden)) {
        break;
      }
      hidden = now;
    }
    return hidden;
  }

  private int pageCount() {
    return taskList.getSections().stream().mapToInt(section -> section.getPageIds().size()).sum();
  }

  /**
   * Runs the page's handler between merging and saving, as every page of a task list event does. A page with a
   * mandatory question that is shown but not answered is refused first, without running the handler: Manage Case
   * reads the condition of a question for its own check against the page's fields alone, so it lets through one whose
   * condition reads an answer from another page.
   */
  public AboutToStartOrSubmitResponse midEvent(String pageId, CaseDetails details, CaseDetails detailsBefore,
                                               MidEvent handler) {
    details.setData(mergeSavedAnswers(details.getData(), pageId));
    if (isNotReadyPage(pageId) && !summarySectionReached(details.getData())) {
      return AboutToStartOrSubmitResponse.builder().data(details.getData())
          .errors(List.of(taskList.getIncompleteMessage())).build();
    }
    JsonNode answersBeforeCallback = snapshot(details.getData());

    List<String> unanswered = unansweredErrors(pageId, answersBeforeCallback);
    if (!unanswered.isEmpty()) {
      saveAnswers(pageId, false, details.getData(), answersBeforeCallback);
      return AboutToStartOrSubmitResponse.builder().data(details.getData()).errors(unanswered).build();
    }

    AboutToStartOrSubmitResponse response = handler == null ? null
        : handler.handle(details, detailsBefore);
    Object data = response != null && response.getData() != null ? response.getData() : details.getData();

    boolean accepted = isAccepted(response);
    saveAnswers(pageId, accepted, data, answersBeforeCallback);

    AboutToStartOrSubmitResponse result = response == null
        ? AboutToStartOrSubmitResponse.builder().data(data).build() : response;
    if (result.getData() == null) {
      result.setData(data);
    }
    if (accepted && summaryFollows(pageId)) {
      result.setData(withSummary(result.getData()));
    }
    return result;
  }

  /**
   * An error for each mandatory question of the page that is shown, as the statuses work it out from the merged
   * answers with the routing the service derives, but has no answer.
   */
  private List<String> unansweredErrors(String pageId, JsonNode answers) {
    JsonNode data = withMetadata(snapshot(withDerivedRouting(answers)));
    return pages.unansweredMandatory(pageId, answers, data).stream()
        .map(field -> requiredMessage(field, data, pages.pageLabel(pageId).orElse("")))
        .distinct()
        .toList();
  }

  /**
   * "Select an answer for", "Upload a file for" or "Enter an answer for" the question as the page asks it, as plain
   * text, or for the page's title when the question has no label of its own.
   */
  private static String requiredMessage(EventPages.AnswerField field, JsonNode data, String pageLabel) {
    String question = plainText(field.label(), data);
    if (question.isEmpty()) {
      question = plainText(pageLabel, data);
    }
    if (question.isEmpty()) {
      return "Answer every question on this page that is not marked as optional";
    }
    String verb = switch (field.type()) {
      case CHOICE -> "Select an answer for";
      case UPLOAD -> "Upload a file for";
      case ENTRY -> "Enter an answer for";
    };
    return verb + " “" + question + "”";
  }

  /**
   * The label without its markup, with its {@code ${field}} placeholders replaced by the answers, or empty when a
   * placeholder has no answer.
   */
  private static String plainText(String label, JsonNode data) {
    if (label == null) {
      return "";
    }
    Matcher matcher = PLACEHOLDER.matcher(label);
    StringBuilder text = new StringBuilder();
    while (matcher.find()) {
      JsonNode value = data.get(matcher.group(1));
      if (AnswerValues.isEmpty(value) || !value.isValueNode()) {
        return "";
      }
      matcher.appendReplacement(text, Matcher.quoteReplacement(value.asText()));
    }
    matcher.appendTail(text);
    return text.toString().replaceAll("<[^>]*>", " ").replaceAll("(?m)^\\s*#+\\s*", "")
        .replaceAll("\\s+", " ").strip();
  }

  /**
   * Manage Case refuses to move on when a response has errors or an error message override. Warnings do not reject
   * a page: CCD always sends {@code ignore_warning=false} to a mid-event callback and holds the user until they
   * acknowledge the warnings itself, so the next Continue is the one that moves on.
   */
  private static boolean isAccepted(AboutToStartOrSubmitResponse response) {
    return response == null
        || (response.getErrors() == null || response.getErrors().isEmpty())
        && (response.getErrorMessageOverride() == null || response.getErrorMessageOverride().isBlank());
  }

  /**
   * Saves the answers and, when {@code pageAccepted}, records {@code pageId} as saved. A page whose callback
   * returned errors saves its answers but is no longer recorded as saved, nor is its section's completion, so the
   * section is In progress and the event cannot be submitted while the rejected answers are in the draft.
   *
   * <p>The editable keys the page owns take the payload's value wholesale, so a part of an answer that the user
   * removed does not survive in the draft. Those that are now empty, which the user cleared, are removed. So are
   * answers that were in {@code before} but a callback has since cleared; a page that loses answers to a callback
   * is no longer recorded as saved. When the page changes the value of one of its keys, its own section is no
   * longer confirmed unless the page completes it. No other section is touched.
   *
   * <p>Only keys of the event's pages are written: the keys the page owns, and the other answers that differ from
   * the draft as it was read, so a value merged in from the draft and left alone cannot overwrite what a colleague
   * saved since. A key the page does not own is never written as an empty list, an empty object or the type's
   * default, and a key the user cannot answer only when a callback changed it or it is on the page. One on the page,
   * such as a flag the event's start set that the page's show conditions read, is kept so that a later page, whose
   * payload Manage Case sends without it, still has it. Case fields outside the event never enter the draft.
   */
  void saveAnswers(String pageId, boolean pageAccepted, Object caseData, JsonNode before) {
    JsonNode after = snapshot(caseData);

    Set<String> ownedKeys = pages.ownedKeys(pageId);
    Set<String> clearedByUser = new HashSet<>();
    ownedKeys.stream().filter(key -> AnswerValues.isEmpty(after.get(key))).forEach(clearedByUser::add);

    if (!pageAccepted) {
      Set<String> unsaved = new HashSet<>(completingPagesOfOwnSection(pageId, caseData, false));
      if (pageId != null) {
        unsaved.add(pageId);
      }
      patch(pageId, after, before, ownedKeys, Set.of(), clearedByUser, Set.of(), unsaved);
      return;
    }

    Set<String> clearedByCallback = new HashSet<>();
    if (before != null && before.isObject()) {
      before.properties().forEach(entry -> {
        JsonNode now = after.get(entry.getKey());
        if (now == null || now.isNull()) {
          clearedByCallback.add(entry.getKey());
        }
      });
    }
    clearedByCallback.removeIf(key -> !pages.isEventKey(key));
    Set<String> removed = new HashSet<>(clearedByCallback);
    removed.addAll(clearedByUser);
    Set<String> replaced = new HashSet<>(ownedKeys);
    replaced.removeAll(removed);

    JsonNode saved = draftAtRead != null ? draftAtRead : readDraft();
    Set<String> unsaved = pages.pagesOwning(clearedByCallback, pageId);
    if (changesAnAnswer(ownedKeys, saved, after)) {
      unsaved.addAll(completingPagesOfOwnSection(pageId, caseData, true));
    }
    unsaved.remove(pageId);

    Set<String> savedPages = new HashSet<>();
    if (pageId != null) {
      savedPages.add(pageId);
    }
    savedPages.removeAll(unsaved);
    patch(pageId, after, before, ownedKeys, replaced, removed, savedPages, unsaved);
  }

  private void patch(String pageId, JsonNode after, JsonNode before, Set<String> ownedKeys,
                     Set<String> alwaysWritten, Set<String> removed, Set<String> savedPages,
                     Set<String> unsavedPages) {
    Set<String> pageKeys = new HashSet<>(pages.fieldKeys(pageId));
    pageKeys.removeAll(hooks.ignoredDraftKeys(after));
    Map<String, JsonNode> values = new HashMap<>();
    after.properties().forEach(entry -> {
      String key = entry.getKey();
      JsonNode value = entry.getValue();
      if (removed.contains(key) || !pages.isEventKey(key) || generatedKeys.contains(key)) {
        return;
      }
      boolean written = alwaysWritten.contains(key)
          || (ownedKeys.contains(key) || !isUnansweredDefault(key, value))
          && (draftAtRead == null || !value.equals(draftAtRead.get(key)))
          && (pages.isAnswerKey(key) || pageKeys.contains(key) || before == null || !value.equals(before.get(key)));
      if (written) {
        values.put(key, value);
      }
    });
    TaskListDraftChanges changes = new TaskListDraftChanges(values, removed, savedPages, unsavedPages);
    if (!changes.isEmpty()) {
      loadedDraft = null;
      store.patch(caseReference, eventId, changes);
    }
  }

  /**
   * Whether the user's answer for any of the keys replaces or clears one the draft held.
   */
  private boolean changesAnAnswer(Set<String> keys, JsonNode saved, JsonNode after) {
    return keys.stream().anyMatch(key -> replacesAnAnswer(
        pages.answerOf(key, saved == null ? null : saved.get(key)),
        pages.answerOf(key, after.get(key))));
  }

  /**
   * A change is an answer the draft held being replaced or cleared; a first answer is not one.
   */
  private static boolean replacesAnAnswer(JsonNode saved, JsonNode now) {
    return !AnswerValues.isEmpty(saved) && (AnswerValues.isEmpty(now) || !sameAnswer(saved, now));
  }

  /**
   * Equal as JSON, except that an array of scalars is a set, whose order does not matter.
   */
  private static boolean sameAnswer(JsonNode saved, JsonNode now) {
    if (saved.isArray() && now.isArray() && isScalarArray(saved) && isScalarArray(now)) {
      return saved.size() == now.size() && toSet(saved).equals(toSet(now));
    }
    if (saved.isObject() && now.isObject() && saved.size() == now.size()) {
      return saved.properties().stream().allMatch(entry -> now.has(entry.getKey())
          && sameAnswer(entry.getValue(), now.get(entry.getKey())));
    }
    if (saved.isArray() && now.isArray() && saved.size() == now.size()) {
      for (int i = 0; i < saved.size(); i++) {
        if (!sameAnswer(saved.get(i), now.get(i))) {
          return false;
        }
      }
      return true;
    }
    return saved.equals(now);
  }

  private static boolean isScalarArray(JsonNode array) {
    for (JsonNode element : array) {
      if (!element.isValueNode()) {
        return false;
      }
    }
    return true;
  }

  private static Set<JsonNode> toSet(JsonNode array) {
    Set<JsonNode> elements = new HashSet<>();
    array.forEach(elements::add);
    return elements;
  }

  /**
   * Every page that completes the page's own section, leaving out the section of a page that is itself one of them
   * when {@code exceptWhenPageCompletes}.
   */
  private Set<String> completingPagesOfOwnSection(String pageId, Object caseData, boolean exceptWhenPageCompletes) {
    Set<String> completing = new HashSet<>();
    Set<String> hidden = hiddenPagesOf(snapshot(caseData));
    taskList.getSections().stream()
        .filter(section -> section.containsPage(pageId))
        .filter(section -> !exceptWhenPageCompletes || !section.completedByFor(caseData, hidden).contains(pageId))
        .forEach(section -> completing.addAll(section.allCompletedByFor(caseData, hidden)));
    return completing;
  }

  /**
   * The statuses of the task list's sections, worked out from the current {@code answers} and the pages the user
   * has saved. A section's questions are those of its pages that are shown, with the routing the service derives
   * worked out again from the answers. Without a draft nothing is answered.
   */
  public List<SectionStatus<Object>> sectionStatuses(JsonNode answers) {
    Optional<String> draft = loadDraft();
    Object evaluated = withDerivedRouting(answers);
    JsonNode data = withMetadata(snapshot(evaluated));
    Set<String> hidden = hiddenPagesOf(data);
    if (draft.isEmpty()) {
      return taskList.statuses(evaluated, Set.of(), hidden, section -> new TaskList.QuestionProgress(
          shownQuestionPages(section, hidden).size(), 0));
    }
    Set<String> saved = savedPageIds(readTree(draft.get()));
    saved.removeAll(hidden);
    JsonNode chosen = withoutUnansweredDefaults((ObjectNode) data, Set.of());
    Map<String, TaskList.QuestionProgress> progress = new HashMap<>();
    return taskList.statuses(evaluated, saved, hidden, section -> progress.computeIfAbsent(section.getId(),
        id -> progressOf(section, hidden, saved, data, chosen)));
  }

  /**
   * The pages whose show condition is false once the answers of hidden pages are taken away, so a page that depends
   * on an answer of a hidden page is hidden too.
   */
  private Set<String> hiddenPagesOf(JsonNode data) {
    return stableHiddenPages(data, Set.of(), pages::ownedKeysOf);
  }

  private List<String> shownQuestionPages(TaskListSection<Object> section, Set<String> hidden) {
    return section.getPageIds().stream()
        .filter(page -> !hidden.contains(page) && pages.isQuestionPage(page))
        .toList();
  }

  private TaskList.QuestionProgress progressOf(TaskListSection<Object> section, Set<String> hidden,
                                               Set<String> saved, JsonNode data, JsonNode chosen) {
    List<String> shown = shownQuestionPages(section, hidden);
    long answered = shown.stream().filter(page -> saved.contains(page)
        ? pages.isAnswered(page, data, true) : pages.isAnswered(page, chosen, data, false)).count();
    return new TaskList.QuestionProgress(shown.size(), (int) answered);
  }

  /**
   * The errors that stop the submission: empty when every section other than the submit section, where it applies,
   * is Done for the merged {@code answers}. A submission with no draft for this event, or an empty one, is held to
   * the task list too, unless the service's hooks allow submitting without a draft.
   */
  public List<String> incompleteErrors(Object answers) {
    Optional<String> draft = loadDraft();
    if (draft.isEmpty() && hooks.submitWithoutDraftAllowed(caseReference, eventId, answers)) {
      return List.of();
    }
    boolean ready = sectionStatuses(snapshot(answers)).stream()
        .filter(status -> !taskList.isSubmitSection(status.section()))
        .allMatch(status -> status.status() == TaskStatus.DONE);
    return ready ? List.of() : List.of(taskList.getIncompleteMessage());
  }

  /**
   * Whether a submission of this data completes the event, to be held to the task list and to discard the draft.
   */
  public boolean completesEvent(Object answers) {
    return hooks.completesEvent(answers);
  }

  public void discardDraft() {
    loadedDraft = null;
    store.reset(caseReference, eventId);
  }

  /**
   * The values of the fields the task list tab shows, for the case as it is viewed. The draft is merged over the
   * case as a submission merges it, so the tab and the submit check agree.
   */
  public Map<String, String> viewValues(JsonNode projectedCase) {
    return TaskListTab.values(taskList, sectionStatuses(viewAnswers(projectedCase)));
  }

  /**
   * As {@link #viewValues}, with the values of the keys that show conditions on other pages read, which the tab
   * holds hidden. They come from the same answers, with the routing the service derives, so Manage Case shows the
   * fields of a page entered from the task list as the statuses count them. A key with no value is left out.
   */
  public Map<String, JsonNode> viewFields(JsonNode projectedCase) {
    JsonNode answers = viewAnswers(projectedCase);
    Map<String, JsonNode> fields = new HashMap<>();
    Set<String> conditionKeys = pages.otherPageConditionKeys();
    if (!conditionKeys.isEmpty()) {
      JsonNode derived = snapshot(withDerivedRouting(answers));
      conditionKeys.forEach(key -> {
        JsonNode value = derived.get(key);
        if (value != null && !value.isNull()) {
          fields.put(key, value);
        }
      });
    }
    TaskListTab.values(taskList, sectionStatuses(answers))
        .forEach((field, value) -> fields.put(field, TextNode.valueOf(value)));
    return fields;
  }

  private JsonNode viewAnswers(JsonNode projectedCase) {
    return loadDraft().map(this::readTree)
        .map(draft -> (JsonNode) mergeDraft(draft, (ObjectNode) projectedCase.deepCopy(), null, true))
        .orElse(projectedCase);
  }

  /**
   * Whether the event has a summary page.
   */
  public boolean hasSummary() {
    return taskList.getSummaryPage() != null;
  }

  /**
   * The field the summary is held in.
   */
  public String summaryField() {
    return TaskListTab.summaryField(taskList);
  }

  /**
   * Whether the summary page can come directly after the page, so that continuing from it shows the summary: the
   * page before the summary page, and the pages before that for as long as the pages between could be hidden.
   */
  public boolean summaryFollows(String pageId) {
    if (!hasSummary()) {
      return false;
    }
    List<String> ordered = taskList.getSections().stream().flatMap(section -> section.getPageIds().stream()).toList();
    for (int index = ordered.indexOf(taskList.getSummaryPage().pageId()) - 1; index >= 0; index--) {
      if (ordered.get(index).equals(pageId)) {
        return true;
      }
      if (!pages.hasShowCondition(ordered.get(index))) {
        return false;
      }
    }
    return false;
  }

  /**
   * The case data with the summary of the answers set in the field the summary page reads, as a JSON object since the
   * case type has no property for it. The data as it is when the event has no summary page, or when the summary
   * cannot be built, which is logged without the cause, as it can quote answers, and leaves the user unstopped: the
   * field then holds the summary page's unavailable text when the service declared one, and is empty otherwise, which
   * hides the page and replaces the summary CCD retained from an earlier page.
   *
   * <p>While the summary page's section is not available yet the summary is empty, and the page shown in its place
   * instead says so and links back to the task list. Otherwise that page's field is empty, which hides it.
   */
  public Object withSummary(Object caseData) {
    if (caseData == null || !hasSummary()) {
      return caseData;
    }
    String html;
    try {
      if (!summarySectionReached(caseData)) {
        return withSummaryFields(caseData, "", notReadyHtml());
      }
      html = summary(caseData).orElse(null);
    } catch (RuntimeException e) {
      log.warn("The summary of the answers of case {} event {} could not be built, so {}: {} at {}", caseReference,
          eventId, taskList.getSummaryUnavailable() == null ? "the page is hidden" : "the unavailable text is shown",
          e.getClass().getName(), stackTop(e));
      html = Objects.requireNonNullElse(taskList.getSummaryUnavailable(), "");
    }
    return html == null ? caseData : withSummaryFields(caseData, html, "");
  }

  private boolean isNotReadyPage(String pageId) {
    return hasSummary() && GeneratedPages.summaryNotReadyPage(taskList.getSummaryPage()).equals(pageId);
  }

  /**
   * Whether the summary page's section is available, as the task list would show it for {@code caseData} with the
   * saved draft merged in. A section that does not apply is not held back.
   */
  private boolean summarySectionReached(Object caseData) {
    String sectionId = taskList.getSummaryPage().sectionId();
    return sectionStatuses(mergedAnswers(caseData)).stream()
        .noneMatch(status -> status.section().getId().equals(sectionId)
            && status.status() == TaskStatus.NOT_AVAILABLE_YET);
  }

  private String notReadyHtml() {
    String title = taskList.getSections().stream()
        .filter(section -> section.getId().equals(taskList.getSummaryPage().sectionId()))
        .map(TaskListSection::getTitle).findFirst().orElse("");
    return "<p class=\"govuk-body\">You need to complete every other section of the task list before you can start “"
        + HtmlUtils.htmlEscape(title, "UTF-8") + "”.</p>"
        + "<p class=\"govuk-body\"><a class=\"govuk-link\" href=\"" + HtmlUtils.htmlEscape(taskListPath, "UTF-8")
        + "\">Return to the task list</a></p>";
  }

  private Object withSummaryFields(Object caseData, String html, String notReadyHtml) {
    try {
      if (mapper.valueToTree(caseData) instanceof ObjectNode object) {
        object.put(summaryField(), html);
        object.put(TaskListTab.summaryNotReadyField(taskList), notReadyHtml);
        return object;
      }
    } catch (RuntimeException e) {
      log.warn("The case data of case {} event {} could not be read to set the summary: {} at {}", caseReference,
          eventId, e.getClass().getName(), stackTop(e));
    }
    return caseData;
  }

  /**
   * The first frames of the stack, which name the failing code without quoting any answer.
   */
  private static String stackTop(Throwable e) {
    return Arrays.stream(e.getStackTrace()).limit(STACK_FRAMES_LOGGED).map(StackTraceElement::toString)
        .collect(Collectors.joining(" <- "));
  }

  /**
   * The summary of every answer, as HTML, for the case as {@code caseData} holds it. The saved draft is merged over it
   * as a submission merges it, and the routing the service derives is worked out again, so the summary agrees with
   * the statuses. Empty when the event has no summary page.
   */
  public Optional<String> summary(Object caseData) {
    if (!hasSummary()) {
      return Optional.empty();
    }
    Object evaluated = withDerivedRouting(mergedAnswers(caseData));
    JsonNode data = withMetadata(snapshot(evaluated));
    String html = summaryRenderer.render(taskList, evaluated, data, hiddenPagesOf(data), hooks::formatSummaryValue);
    return Optional.of(html.isEmpty() ? EMPTY_SUMMARY : html);
  }

  /**
   * The case data with the saved draft merged over it as a submission merges it.
   */
  private JsonNode mergedAnswers(Object caseData) {
    ObjectNode base = (ObjectNode) snapshot(caseData);
    return loadDraft().map(this::readTree)
        .map(draft -> (JsonNode) mergeDraft(draft, base, null, true)).orElse(base);
  }

  private Set<String> savedPageIds(JsonNode draft) {
    Set<String> found = new HashSet<>();
    JsonNode saved = draft.get(TaskListDraftChanges.SAVED_PAGE_IDS_KEY);
    if (saved != null && saved.isArray()) {
      saved.forEach(page -> found.add(page.asText()));
    }
    return found;
  }

  private Object withDerivedRouting(JsonNode answers) {
    Object data = toCase(answers);
    hooks.deriveRouting(data);
    return data;
  }

  private ObjectNode mergeWithDerivedRouting(ObjectNode draft, ObjectNode payload, Set<String> currentKeys) {
    ObjectNode merged = payload.deepCopy();
    draft.properties().forEach(entry -> {
      JsonNode existing = merged.get(entry.getKey());
      if ((currentKeys.contains(entry.getKey()) || !pages.isAnswerKey(entry.getKey()))
          && existing instanceof ObjectNode existingObject
          && entry.getValue() instanceof ObjectNode draftObject) {
        merged.set(entry.getKey(), deepMerge(existingObject, draftObject));
      } else {
        merged.set(entry.getKey(), entry.getValue());
      }
    });
    Object answers = toCase(merged);
    JsonNode before = snapshot(answers);
    hooks.deriveRouting(answers);
    JsonNode derived = snapshot(answers);
    derived.properties().forEach(entry -> {
      if (!entry.getValue().equals(before.get(entry.getKey()))) {
        merged.set(entry.getKey(), entry.getValue());
      }
    });
    before.properties().forEach(entry -> {
      if (!derived.has(entry.getKey())) {
        merged.remove(entry.getKey());
      }
    });
    return merged;
  }

  /**
   * {@code patch} over {@code base}: objects merge, anything else, lists included, is the patch's. For keys the user
   * cannot answer or that the current page answers, which the draft holds only in part. The draft's value of any
   * other answer replaces the payload's whole, so a member the user cleared stays gone.
   */
  private static ObjectNode deepMerge(ObjectNode base, ObjectNode patch) {
    ObjectNode result = base.deepCopy();
    patch.properties().forEach(entry -> {
      JsonNode existing = result.get(entry.getKey());
      if (existing instanceof ObjectNode existingObject && entry.getValue() instanceof ObjectNode patchObject) {
        result.set(entry.getKey(), deepMerge(existingObject, patchObject));
      } else {
        result.set(entry.getKey(), entry.getValue());
      }
    });
    return result;
  }

  /**
   * The draft's answers: everything but the progress it records, and the keys the service ignores.
   */
  private ObjectNode answersOf(JsonNode draft) {
    ObjectNode answers = draft instanceof ObjectNode object ? object.deepCopy() : mapper.createObjectNode();
    answers.remove(TaskListDraftChanges.SAVED_PAGE_IDS_KEY);
    answers.remove(hooks.ignoredDraftKeys(answers));
    return answers;
  }

  public JsonNode snapshot(Object caseData) {
    return snapshotMapper.valueToTree(caseData);
  }

  private Object toCase(JsonNode json) {
    try {
      return mapper.treeToValue(json, caseClass);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(("Failed to read the answers of event %s (%s); the cause is left out as it can"
          + " quote them").formatted(eventId, e.getClass().getSimpleName()));
    }
  }

  private JsonNode readDraft() {
    return loadDraft().map(this::readTree).orElse(null);
  }

  /**
   * The saved draft. One with no answers and no saved pages is no draft, as {@link TaskListDraftStore#reset} may
   * delete it or leave it empty.
   */
  private Optional<String> loadDraft() {
    if (loadedDraft == null) {
      loadedDraft = store.load(caseReference, eventId).filter(json -> {
        JsonNode draft = readTree(json);
        return !answersOf(draft).isEmpty() || !savedPageIds(draft).isEmpty();
      });
    }
    return loadedDraft;
  }

  /**
   * The data with the case metadata that show conditions can refer to, as Manage Case holds it. For evaluation
   * only: the metadata never belongs in the case data or the draft.
   */
  private JsonNode withMetadata(JsonNode data) {
    ObjectNode evaluated = data instanceof ObjectNode object ? object.deepCopy() : mapper.createObjectNode();
    metadata.forEach(evaluated::put);
    return evaluated;
  }

  /**
   * The payload without what the typed case fills in for the answers it was not sent, except under
   * {@code authoritativeKeys}, which the payload alone answers.
   */
  private ObjectNode withoutUnansweredDefaults(ObjectNode payload, Set<String> authoritativeKeys) {
    ObjectNode kept = mapper.createObjectNode();
    payload.properties().forEach(entry -> {
      JsonNode value = authoritativeKeys.contains(entry.getKey()) ? entry.getValue()
          : answered(entry.getValue(), defaults.get(entry.getKey()));
      if (value != null) {
        kept.set(entry.getKey(), value);
      }
    });
    return kept;
  }

  private boolean isUnansweredDefault(String key, JsonNode value) {
    return answered(value, defaults.get(key)) == null;
  }

  /**
   * The part of the value that is not what a case with no answers holds, or null when there is none. An empty list
   * or object the case does not default to is a stored value, not a default.
   */
  private static JsonNode answered(JsonNode value, JsonNode defaultValue) {
    if (value == null || value.isNull() || value.equals(defaultValue)) {
      return null;
    }
    if (value.isArray()) {
      return value;
    }
    if (value instanceof ObjectNode object) {
      ObjectNode kept = JsonNodeFactory.instance.objectNode();
      object.properties().forEach(entry -> {
        JsonNode member = answered(entry.getValue(), defaultValue == null ? null : defaultValue.get(entry.getKey()));
        if (member != null) {
          kept.set(entry.getKey(), member);
        }
      });
      if (kept.isEmpty()) {
        return object.isEmpty() ? object : null;
      }
      return kept;
    }
    return value;
  }

  private JsonNode readTree(String json) {
    try {
      return mapper.readTree(json);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(("Failed to read the saved answers of event %s (%s); the cause is left out as it"
          + " can quote them").formatted(eventId, e.getClass().getSimpleName()));
    }
  }
}
