package uk.gov.hmcts.ccd.sdk.runtime;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import uk.gov.hmcts.ccd.sdk.api.CaseDetails;
import uk.gov.hmcts.ccd.sdk.api.callback.AboutToStartOrSubmitResponse;
import uk.gov.hmcts.ccd.sdk.api.callback.MidEvent;
import uk.gov.hmcts.ccd.sdk.tasklist.AnswerValues;
import uk.gov.hmcts.ccd.sdk.tasklist.EventPages;
import uk.gov.hmcts.ccd.sdk.tasklist.SectionStatus;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskList;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListDraftChanges;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListDraftStore;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListHooks;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListSection;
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
@SuppressWarnings({"unchecked", "rawtypes"})
public final class TaskListSession {

  private final long caseReference;
  private final String eventId;
  private final TaskList<Object> taskList;
  private final EventPages pages;
  private final TaskListHooks<Object> hooks;
  private final TaskListDraftStore store;
  private final Class<?> caseClass;
  private final ObjectMapper mapper;
  private final ObjectMapper snapshotMapper;
  private final Map<String, String> metadata;
  private JsonNode draftAtRead;
  private Optional<String> loadedDraft;
  private JsonNode defaults;

  TaskListSession(long caseReference, String eventId, TaskList<?> taskList, TaskListHooks<?> hooks,
                  TaskListDraftStore store, Class<?> caseClass, ObjectMapper mapper, Map<String, String> metadata) {
    this.caseReference = caseReference;
    this.eventId = eventId;
    this.taskList = (TaskList<Object>) taskList;
    this.pages = taskList.getEventPages();
    this.hooks = (TaskListHooks<Object>) hooks;
    this.store = store;
    this.caseClass = caseClass;
    this.mapper = mapper;
    this.metadata = metadata;
    this.snapshotMapper = mapper.copy().setSerializationInclusion(com.fasterxml.jackson.annotation.JsonInclude.Include
        .NON_NULL);
  }

  public TaskList<?> taskList() {
    return taskList;
  }

  /**
   * The case data with the saved draft underneath it, where the payload has no value of its own. Values in the
   * payload win, except that outside the current page's own answers an empty list, an empty object and a value the
   * case data type defaults to are not values of the payload's own: the payload is built from the typed case, which
   * fills them in for whatever it was not sent. Without a draft the payload is returned as it is.
   *
   * @param currentPageId the page being continued, or null
   */
  public Object mergeSavedAnswers(Object caseData, String currentPageId) {
    return merge(caseData, currentPageId, false);
  }

  /**
   * As {@link #mergeSavedAnswers}, for the data a submit acts on: nothing a hidden page owns is brought back,
   * including answers other pages' conditions refer to, which a mid-event keeps for routing.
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
    ObjectNode draft = answersOf(saved);
    pages.removeAnswers(draft, pages.ownedKeys(currentPageId));

    ObjectNode payload = withoutUnansweredDefaults((ObjectNode) snapshot(caseData), pages.ownedKeys(currentPageId));
    ObjectNode merged = mergeWithDerivedRouting(draft, payload);
    Set<String> hiddenPages = pages.hiddenPages(withMetadata(merged),
        currentPageId == null ? Set.of() : Set.of(currentPageId));
    Set<String> hiddenKeys = forSubmit ? pages.ownedKeysOf(hiddenPages) : pages.answerKeysOf(hiddenPages);
    if (!hiddenKeys.isEmpty()) {
      pages.removeAnswers(draft, hiddenKeys);
      merged = mergeWithDerivedRouting(draft, payload);
    }
    draftAtRead = saved;
    return toCase(merged);
  }

  /**

   * Runs the page's handler between merging and saving, as every page of a task list event does.

   */
  public AboutToStartOrSubmitResponse midEvent(String pageId, CaseDetails details, CaseDetails detailsBefore,
                                               MidEvent handler, boolean ignoreWarning) {
    details.setData(mergeSavedAnswers(details.getData(), pageId));
    JsonNode answersBeforeCallback = snapshot(details.getData());

    AboutToStartOrSubmitResponse response = handler == null ? null
        : handler.handle(details, detailsBefore, ignoreWarning);
    Object data = response != null && response.getData() != null ? response.getData() : details.getData();

    saveAnswers(pageId, isAccepted(response, ignoreWarning), data, answersBeforeCallback);

    if (response == null) {
      return AboutToStartOrSubmitResponse.builder().data(data).build();
    }
    if (response.getData() == null) {
      response.setData(data);
    }
    return response;
  }

  /**
   * Manage Case refuses to move on when a response has errors or an error message override. It also holds the user
   * on the page while there are warnings, until they acknowledge them and the request comes back with
   * {@code ignore_warning}; only then is the page accepted.
   */
  private static boolean isAccepted(AboutToStartOrSubmitResponse response, boolean ignoreWarning) {
    return response == null
        || (response.getErrors() == null || response.getErrors().isEmpty())
        && (response.getErrorMessageOverride() == null || response.getErrorMessageOverride().isBlank())
        && (ignoreWarning || response.getWarnings() == null || response.getWarnings().isEmpty());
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
   * default, and a key the user cannot answer only when a callback changed it. Case fields outside the event never
   * enter the draft.
   */
  void saveAnswers(String pageId, boolean pageAccepted, Object caseData, JsonNode before) {
    JsonNode after = snapshot(caseData);
    JsonNode saved = draftAtRead != null ? draftAtRead : readDraft();

    if (!pageAccepted) {
      Set<String> unsaved = new HashSet<>(completingPagesOfOwnSection(pageId, caseData));
      if (pageId != null) {
        unsaved.add(pageId);
      }
      Set<String> seeded = legacyPagesWithAnswers(saved, caseData);
      seeded.removeAll(unsaved);
      patch(after, before, pages.ownedKeys(pageId), Set.of(), Set.of(), seeded, unsaved);
      return;
    }

    Set<String> ownedKeys = pages.ownedKeys(pageId);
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
    ownedKeys.stream().filter(key -> AnswerValues.isEmpty(after.get(key))).forEach(removed::add);
    Set<String> replaced = new HashSet<>(ownedKeys);
    replaced.removeAll(removed);

    Set<String> unsaved = pages.pagesOwning(clearedByCallback, pageId);
    if (changesAnAnswer(ownedKeys, saved, after)) {
      unsaved.addAll(completingPagesToWithdraw(pageId, caseData));
    }

    Set<String> savedPages = legacyPagesWithAnswers(saved, caseData);
    savedPages.removeAll(unsaved);
    if (pageId != null) {
      savedPages.add(pageId);
    }
    patch(after, before, ownedKeys, replaced, removed, savedPages, unsaved);
  }

  private void patch(JsonNode after, JsonNode before, Set<String> ownedKeys, Set<String> alwaysWritten,
                     Set<String> removed, Set<String> savedPages, Set<String> unsavedPages) {
    Map<String, JsonNode> values = new HashMap<>();
    after.properties().forEach(entry -> {
      String key = entry.getKey();
      JsonNode value = entry.getValue();
      if (removed.contains(key) || !pages.isEventKey(key)) {
        return;
      }
      boolean written = alwaysWritten.contains(key)
          || (ownedKeys.contains(key) || !isUnansweredDefault(key, value))
          && (draftAtRead == null || !value.equals(draftAtRead.get(key)))
          && (pages.isAnswerKey(key) || before == null || !value.equals(before.get(key)));
      if (written) {
        values.put(key, value);
      }
    });
    TaskListDraftChanges changes = new TaskListDraftChanges(values, removed, savedPages, unsavedPages);
    if (!changes.isEmpty()) {
      forgetLoadedDraft();
      store.patch(caseReference, eventId, changes);
    }
  }

  private void forgetLoadedDraft() {
    loadedDraft = null;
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

  private Set<String> completingPagesOfOwnSection(String pageId, Object caseData) {
    Set<String> completing = new HashSet<>();
    taskList.getSections().stream()
        .filter(section -> section.containsPage(pageId))
        .forEach(section -> completing.addAll(section.allCompletedByFor(caseData)));
    return completing;
  }

  /**

   * The completing pages of the saved page's own section, unless the page is one of them.

   */
  private Set<String> completingPagesToWithdraw(String pageId, Object caseData) {
    Set<String> completing = new HashSet<>();
    taskList.getSections().stream()
        .filter(section -> section.containsPage(pageId))
        .filter(section -> !section.completedByFor(caseData).contains(pageId))
        .forEach(section -> completing.addAll(section.allCompletedByFor(caseData)));
    return completing;
  }

  /**
   * Whether the draft has answers but no saved pages key, as one saved before progress was recorded. A draft with
   * no answers is not one.
   */
  private boolean isLegacyDraft(JsonNode draft) {
    return draft instanceof ObjectNode && !draft.has(TaskListDraftChanges.SAVED_PAGE_IDS_KEY)
        && answersOf(draft).properties().stream().anyMatch(entry -> !AnswerValues.isEmpty(entry.getValue()));
  }

  /**
   * For a legacy draft, every task list page that has answers in it, and the completing pages of each section whose
   * shown questions are all answered, so that recording the first page does not lose what the draft already shows
   * is done. Empty for any other draft.
   */
  private Set<String> legacyPagesWithAnswers(JsonNode draft, Object caseData) {
    if (!isLegacyDraft(draft)) {
      return new HashSet<>();
    }
    return legacyPages(draft, caseData);
  }

  private Set<String> legacyPages(JsonNode answers, Object caseData) {
    Set<String> found = new HashSet<>();
    taskList.getSections().forEach(section -> section.getPageIds().stream()
        .filter(page -> pages.ownedKeys(page).stream().anyMatch(key -> EventPages.hasValue(answers.get(key))))
        .forEach(found::add));
    JsonNode evaluated = withMetadata(answers);
    Set<String> hidden = pages.hiddenPages(evaluated, Set.of());
    taskList.getSections().forEach(section -> {
      TaskList.QuestionProgress progress = progressOf(section, hidden, found, evaluated);
      if (progress.answered() > 0 && progress.allAnswered()) {
        found.addAll(section.completedByFor(caseData));
      }
    });
    return found;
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
    Set<String> hidden = pages.hiddenPages(data, Set.of());
    if (draft.isEmpty()) {
      return taskList.statuses(evaluated, Set.of(), section -> new TaskList.QuestionProgress(
          shownQuestionPages(section, hidden).size(), 0));
    }
    JsonNode savedDraft = readTree(draft.get());
    Set<String> saved = isLegacyDraft(savedDraft)
        ? legacyPages(data, evaluated)
        : savedPageIds(savedDraft);
    saved.removeAll(hidden);
    return taskList.statuses(evaluated, saved, section -> progressOf(section, hidden, saved, data));
  }

  private List<String> shownQuestionPages(TaskListSection<Object> section, Set<String> hidden) {
    return section.getPageIds().stream()
        .filter(page -> !hidden.contains(page) && pages.isQuestionPage(page))
        .toList();
  }

  private TaskList.QuestionProgress progressOf(TaskListSection<Object> section, Set<String> hidden,
                                               Set<String> saved, JsonNode data) {
    List<String> shown = shownQuestionPages(section, hidden);
    long answered = shown.stream().filter(page -> pages.isAnswered(page, data, saved.contains(page))).count();
    return new TaskList.QuestionProgress(shown.size(), (int) answered);
  }

  /**
   * The errors that stop the submission: empty when every section other than the submit section, where it applies,
   * is Done for the merged {@code answers}. A submission with no draft for this event is not held to the task
   * list, as every page of the event saves one; only direct API callers, such as functional tests, submit with
   * none. Nor is a draft with answers but no saved pages.
   */
  public List<String> incompleteErrors(Object answers) {
    Optional<String> draft = loadDraft();
    if (draft.isEmpty() || isLegacyDraft(readTree(draft.get()))) {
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
    forgetLoadedDraft();
    store.reset(caseReference, eventId);
  }

  /**

   * The values of the fields the task list tab shows, for the case as it is viewed.

   */
  public Map<String, String> viewValues(JsonNode projectedCase) {
    ObjectNode answers = projectedCase.deepCopy();
    loadDraft().map(this::readTree).ifPresent(draft -> {
      Set<String> allPages = new LinkedHashSet<>();
      taskList.getSections().forEach(section -> allPages.addAll(section.getPageIds()));
      pages.ownedKeysOf(allPages).forEach(key -> {
        if (draft.has(key)) {
          answers.set(key, draft.get(key));
        }
      });
    });
    return TaskListTab.values(taskList, sectionStatuses(answers));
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

  private ObjectNode mergeWithDerivedRouting(ObjectNode draft, ObjectNode payload) {
    ObjectNode merged = deepMerge(draft, payload);
    Object answers = toCase(merged);
    JsonNode before = snapshot(answers);
    hooks.deriveRouting(answers);
    snapshot(answers).properties().forEach(entry -> {
      if (!entry.getValue().equals(before.get(entry.getKey()))) {
        merged.set(entry.getKey(), entry.getValue());
      }
    });
    return merged;
  }

  /**

   * {@code patch} over {@code base}: objects merge, anything else, lists included, is the patch's.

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
      throw new IllegalStateException("Failed to read the answers of event " + eventId, e);
    }
  }

  private JsonNode readDraft() {
    return loadDraft().map(this::readTree).orElse(null);
  }

  private Optional<String> loadDraft() {
    if (loadedDraft == null) {
      loadedDraft = store.load(caseReference, eventId);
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
          : answered(entry.getValue(), defaults().get(entry.getKey()));
      if (value != null) {
        kept.set(entry.getKey(), value);
      }
    });
    return kept;
  }

  private boolean isUnansweredDefault(String key, JsonNode value) {
    return answered(value, defaults().get(key)) == null;
  }

  /**
   * The part of the value that is more than an empty list, an empty object or what a case with no answers holds, or
   * null when there is none.
   */
  private static JsonNode answered(JsonNode value, JsonNode defaultValue) {
    if (value == null || value.isNull() || value.equals(defaultValue)) {
      return null;
    }
    if (value.isArray()) {
      return value.isEmpty() ? null : value;
    }
    if (value instanceof ObjectNode object) {
      ObjectNode kept = JsonNodeFactory.instance.objectNode();
      object.properties().forEach(entry -> {
        JsonNode member = answered(entry.getValue(), defaultValue == null ? null : defaultValue.get(entry.getKey()));
        if (member != null) {
          kept.set(entry.getKey(), member);
        }
      });
      return kept.isEmpty() ? null : kept;
    }
    return value;
  }

  private JsonNode defaults() {
    if (defaults == null) {
      defaults = snapshot(toCase(mapper.createObjectNode()));
    }
    return defaults;
  }

  private JsonNode readTree(String json) {
    try {
      return mapper.readTree(json);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("Failed to read the saved answers of event " + eventId, e);
    }
  }
}
