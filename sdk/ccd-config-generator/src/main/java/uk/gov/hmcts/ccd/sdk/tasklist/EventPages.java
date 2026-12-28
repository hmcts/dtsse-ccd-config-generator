package uk.gov.hmcts.ccd.sdk.tasklist;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.StreamSupport;
import uk.gov.hmcts.ccd.sdk.api.DisplayContext;
import uk.gov.hmcts.ccd.sdk.api.Field;
import uk.gov.hmcts.ccd.sdk.api.FieldCollection;
import uk.gov.hmcts.ccd.sdk.type.Document;

/**
 * What an event's pages ask for and when they are shown, read from the SDK's field collection. Only a page's
 * editable fields, those the user can answer, count as the page's own; a read-only or never-shown field is routing
 * state that Manage Case leaves out of a payload.
 *
 * <p>The field IDs there are the JSON keys of the case data: fields of {@code @JsonUnwrapped} objects appear flat
 * with their prefix, and a complex field appears under its own name, with the members of a complex nested in it at
 * any depth.
 */
public final class EventPages {

  /**
   * The options of a list field, which are on offer, and the same for every user, rather than chosen.
   */
  public static final Set<String> LIST_OPTION_KEYS = Set.of("listItems", "list_items");

  private final Map<String, Set<String>> ownedKeys;
  private final Map<String, String> showConditions;
  private final Map<String, List<AnswerField>> members;
  private final Set<String> keysUsedInConditions;
  private final Map<String, List<AnswerField>> pageFields;
  private final Set<String> answerKeys;
  private final Set<String> fieldKeys;
  private final Map<String, String> pageLabels;
  private final Set<String> otherPageConditionKeys;
  private final Map<String, Set<String>> pageKeys;
  private final Map<String, List<AnswerField>> pageQuestions;

  /**
   * A question the user answers on a page.
   *
   * @param id the key of the answer in the case data
   * @param label the question as the page asks it, blank when the field is labelled by its members
   * @param showCondition when the question is shown, or null when always
   * @param members for a complex answer, the members the user can answer, each with its own members when it is a
   *     complex
   * @param mandatory whether the user must answer the question when it is shown
   * @param memberShowCondition for a member of a complex, the condition its complex type declares, which is read
   *     against the complex that holds the member and applies only when the event sets no {@code showCondition}
   * @param type how the user gives the answer
   */
  public record AnswerField(String id, String label, String showCondition, List<AnswerField> members,
                            boolean mandatory, String memberShowCondition, AnswerType type) {

    public AnswerField(String id, String label, String showCondition, List<AnswerField> members,
                       boolean mandatory, String memberShowCondition) {
      this(id, label, showCondition, members, mandatory, memberShowCondition, AnswerType.ENTRY);
    }

    public AnswerField(String id, String label, String showCondition, List<AnswerField> members) {
      this(id, label, showCondition, members, false);
    }

    public AnswerField(String id, String label, String showCondition, List<AnswerField> members,
                       boolean mandatory) {
      this(id, label, showCondition, members, mandatory, null);
    }

    /**
     * Whether Manage Case shows the question. The event's condition is read against the case data, as Manage Case
     * reads a CaseEventToComplexTypes condition, which replaces the complex type's own. That one names the other
     * members of the same complex, so it is read against {@code holder}, the complex or collection item that holds
     * this member.
     *
     * @param holder the value that holds the question: the case data for a field of the case
     * @param data the case data
     */
    public boolean isShown(JsonNode holder, JsonNode data) {
      if (showCondition != null) {
        return ShowConditionEvaluator.isVisible(showCondition, data);
      }
      return memberShowCondition == null || ShowConditionEvaluator.isVisible(memberShowCondition, holder);
    }
  }

  /**
   * How the user gives an answer: by choosing from options, by uploading a file, or by entering it.
   */
  public enum AnswerType {
    CHOICE, UPLOAD, ENTRY;

    @SuppressWarnings("rawtypes")
    static AnswerType of(Class type) {
      if (type == null) {
        return ENTRY;
      }
      String name = type.getSimpleName();
      if (type.isEnum() || type == Boolean.class || type == boolean.class || Set.class.isAssignableFrom(type)
          || name.startsWith("Dynamic") && name.endsWith("List")) {
        return CHOICE;
      }
      return type == Document.class ? UPLOAD : ENTRY;
    }
  }

  /**
   * The pages of an event.
   *
   * @param answerKeys every key the user can answer on any page, including one shown on several pages
   * @param fieldKeys every key on any page, answerable or not, or null for the answerable ones
   */
  public EventPages(Map<String, Set<String>> ownedKeys, Map<String, String> showConditions,
                    Map<String, List<AnswerField>> members, Map<String, List<AnswerField>> pageFields,
                    Set<String> answerKeys, Set<String> fieldKeys) {
    this(ownedKeys, showConditions, members, pageFields, answerKeys, fieldKeys, Map.of());
  }

  /**
   * As above, with the label each page declares with {@code pageLabel(...)}, by page ID.
   */
  public EventPages(Map<String, Set<String>> ownedKeys, Map<String, String> showConditions,
                    Map<String, List<AnswerField>> members, Map<String, List<AnswerField>> pageFields,
                    Set<String> answerKeys, Set<String> fieldKeys, Map<String, String> pageLabels) {
    this(ownedKeys, showConditions, members, pageFields, answerKeys, fieldKeys, pageLabels, Set.of(), Map.of(),
        pageFields);
  }

  private EventPages(Map<String, Set<String>> ownedKeys, Map<String, String> showConditions,
                     Map<String, List<AnswerField>> members, Map<String, List<AnswerField>> pageFields,
                     Set<String> answerKeys, Set<String> fieldKeys, Map<String, String> pageLabels,
                     Set<String> otherPageConditionKeys, Map<String, Set<String>> pageKeys,
                     Map<String, List<AnswerField>> pageQuestions) {
    this.otherPageConditionKeys = otherPageConditionKeys;
    this.pageKeys = pageKeys;
    this.pageQuestions = pageQuestions;
    this.pageLabels = pageLabels;
    this.ownedKeys = ownedKeys;
    this.showConditions = showConditions;
    this.members = members;
    this.pageFields = pageFields;
    this.keysUsedInConditions = keysUsedIn(showConditions);
    this.answerKeys = answerKeys;
    this.fieldKeys = fieldKeys == null ? answerKeys : fieldKeys;
  }

  /**
   * An editable key belongs to each page it is editable on, so the user can replace or clear it from any of them.
   * A page is answered by every editable key it has. Hiding pages takes a key away only when every page it is
   * editable on is hidden.
   */
  @SuppressWarnings({"rawtypes", "unchecked"})
  public static EventPages from(FieldCollection fieldCollection) {
    Map<String, Set<String>> pagesByKey = new HashMap<>();
    Set<String> editableKeys = new HashSet<>();
    Map<String, String> conditions = new HashMap<>();
    Map<String, List<AnswerField>> answerFields = new HashMap<>();
    Map<String, List<AnswerField>> questionsOnPage = new HashMap<>();
    Map<String, List<AnswerField>> membersByRoot = membersByRoot(fieldCollection);
    if (fieldCollection != null) {
      if (fieldCollection.getFields() != null) {
        for (Field.FieldBuilder builder : fieldCollection.getFields()) {
          Field field = builder.build();
          if (field.getPage() != null && field.getId() != null) {
            pagesByKey.computeIfAbsent(field.getId(), id -> new HashSet<>()).add(field.getPage());
            if (isEditable(field)) {
              editableKeys.add(field.getId());
              answerFields.computeIfAbsent(field.getPage(), page -> new ArrayList<>())
                  .add(answerField(field, membersByRoot, null));
              questionsOnPage.computeIfAbsent(field.getPage(), page -> new ArrayList<>())
                  .add(answerField(field, membersByRoot(fieldCollection, field.getPage()), null));
            }
          }
        }
      }
      if (fieldCollection.getPageShowConditions() != null) {
        conditions.putAll(fieldCollection.getPageShowConditions());
      }
    }

    Map<String, Set<String>> owned = new HashMap<>();
    answerFields.forEach((page, questions) -> questions.forEach(
        question -> owned.computeIfAbsent(page, id -> new HashSet<>()).add(question.id())));
    return new EventPages(owned, conditions, membersByRoot, answerFields, editableKeys, pagesByKey.keySet(),
        fieldCollection == null || fieldCollection.getPageLabels() == null ? Map.of()
            : Map.copyOf(fieldCollection.getPageLabels()),
        conditionKeysFromOtherPages(fieldCollection, pagesByKey), keysByPage(pagesByKey), questionsOnPage);
  }

  private static Map<String, Set<String>> keysByPage(Map<String, Set<String>> pagesByKey) {
    Map<String, Set<String>> byPage = new HashMap<>();
    pagesByKey.forEach((key, keyPages) -> keyPages.forEach(
        page -> byPage.computeIfAbsent(page, id -> new HashSet<>()).add(key)));
    return byPage;
  }

  /**
   * The keys of the event that a field's or a complex member's show condition reads but that are on none of the
   * pages the field is on. Manage Case reads such a condition against the case as viewed and the fields of the
   * pages visited in the session, so a user who enters at a later page has none of these values unless the case
   * view holds them.
   */
  @SuppressWarnings({"rawtypes", "unchecked"})
  private static Set<String> conditionKeysFromOtherPages(FieldCollection fieldCollection,
                                                        Map<String, Set<String>> pagesByKey) {
    Set<String> keys = new TreeSet<>();
    if (fieldCollection == null || fieldCollection.getFields() == null) {
      return keys;
    }
    for (Field.FieldBuilder builder : fieldCollection.getFields()) {
      Field field = builder.build();
      if (field.getPage() != null && field.getId() != null) {
        addOtherPageKeys(field.getShowCondition(), Set.of(field.getPage()), pagesByKey, keys);
      }
    }
    if (fieldCollection.getComplexFields() != null) {
      for (FieldCollection.FieldCollectionBuilder complex : fieldCollection.getComplexFields()) {
        FieldCollection built = complex.build();
        addMemberConditionKeys(built, pagesByKey.getOrDefault(built.getRootFieldname(), Set.of()), pagesByKey, keys);
      }
    }
    return keys;
  }

  @SuppressWarnings({"rawtypes", "unchecked"})
  private static void addMemberConditionKeys(FieldCollection complex, Set<String> pages,
                                             Map<String, Set<String>> pagesByKey, Set<String> keys) {
    if (pages.isEmpty()) {
      return;
    }
    if (complex.getFields() != null) {
      for (Field.FieldBuilder builder : complex.getFields()) {
        addOtherPageKeys(builder.build().getShowCondition(), pages, pagesByKey, keys);
      }
    }
    if (complex.getComplexFields() != null) {
      for (FieldCollection.FieldCollectionBuilder nested : complex.getComplexFields()) {
        addMemberConditionKeys(nested.build(), pages, pagesByKey, keys);
      }
    }
  }

  private static void addOtherPageKeys(String condition, Set<String> pages, Map<String, Set<String>> pagesByKey,
                                       Set<String> keys) {
    if (condition == null || condition.isBlank()) {
      return;
    }
    Set<String> references;
    try {
      references = ShowConditionEvaluator.fieldReferences(condition);
    } catch (IllegalArgumentException e) {
      return;
    }
    references.stream()
        .map(reference -> reference.split("\\.")[0])
        .filter(key -> pagesByKey.containsKey(key) && pagesByKey.get(key).stream().noneMatch(pages::contains))
        .forEach(keys::add);
  }

  @SuppressWarnings({"rawtypes", "unchecked"})
  private static AnswerField answerField(Field field, Map<String, List<AnswerField>> membersByRoot,
                                         String memberShowCondition) {
    return new AnswerField(field.getId(), labelOf(field), field.getShowCondition(),
        membersByRoot.getOrDefault(field.getId(), List.of()),
        field.getContext() == DisplayContext.Mandatory, memberShowCondition, AnswerType.of(field.getClazz()));
  }

  @SuppressWarnings("rawtypes")
  private static String labelOf(Field field) {
    if (field.getCaseEventFieldLabel() != null && !field.getCaseEventFieldLabel().isBlank()) {
      return field.getCaseEventFieldLabel().strip();
    }
    return field.getLabel() == null ? "" : field.getLabel().strip();
  }

  /**
   * The members of each complex scope opened in the collection, whatever the depth it is nested at. A complex
   * opened more than once contributes the members of each scope.
   */
  @SuppressWarnings({"rawtypes", "unchecked"})
  private static Map<String, List<AnswerField>> membersByRoot(FieldCollection fieldCollection) {
    Map<String, List<AnswerField>> byRoot = new HashMap<>();
    if (fieldCollection != null && fieldCollection.getComplexFields() != null) {
      for (FieldCollection.FieldCollectionBuilder complex : fieldCollection.getComplexFields()) {
        FieldCollection built = complex.build();
        byRoot.merge(built.getRootFieldname(), membersOf(built), EventPages::mergeMembers);
      }
    }
    return byRoot;
  }

  /**
   * As {@link #membersByRoot(FieldCollection)}, from the complex scopes opened on the page alone, so a member another
   * page asks is not taken for one of this page's questions.
   */
  @SuppressWarnings({"rawtypes", "unchecked"})
  private static Map<String, List<AnswerField>> membersByRoot(FieldCollection fieldCollection, String page) {
    Map<String, List<AnswerField>> byRoot = new HashMap<>();
    if (fieldCollection != null && fieldCollection.getComplexFields() != null) {
      for (FieldCollection.FieldCollectionBuilder complex : fieldCollection.getComplexFields()) {
        FieldCollection built = complex.build();
        if (page.equals(pageOf(built))) {
          byRoot.merge(built.getRootFieldname(), membersOf(built), EventPages::mergeMembers);
        }
      }
    }
    return byRoot;
  }

  /**
   * The page a complex scope is opened on, which each of its fields is on, or null when it has none.
   */
  @SuppressWarnings({"rawtypes", "unchecked"})
  private static String pageOf(FieldCollection complex) {
    if (complex.getFields() != null) {
      for (Field.FieldBuilder builder : complex.getFields()) {
        String page = builder.build().getPage();
        if (page != null) {
          return page;
        }
      }
    }
    if (complex.getComplexFields() != null) {
      for (FieldCollection.FieldCollectionBuilder nested : complex.getComplexFields()) {
        String page = pageOf(nested.build());
        if (page != null) {
          return page;
        }
      }
    }
    return null;
  }

  @SuppressWarnings({"rawtypes", "unchecked"})
  private static List<AnswerField> membersOf(FieldCollection complex) {
    Map<String, List<AnswerField>> nested = membersByRoot(complex);
    List<AnswerField> members = new ArrayList<>();
    if (complex.getFields() != null) {
      for (Field.FieldBuilder builder : complex.getFields()) {
        Field field = builder.build();
        if (isEditable(field)) {
          members.add(answerField(field, nested, field.getDeclaredShowCondition()));
        }
      }
    }
    // A complex member of a complex is not registered as a field, only as a scope of its own.
    Map<String, String> nestedConditions = new HashMap<>();
    if (complex.getComplexFields() != null) {
      for (FieldCollection.FieldCollectionBuilder scope : complex.getComplexFields()) {
        FieldCollection built = scope.build();
        if (built.getRootDeclaredShowCondition() != null) {
          nestedConditions.putIfAbsent(built.getRootFieldname(), built.getRootDeclaredShowCondition());
        }
      }
    }
    nested.forEach((root, nestedMembers) -> {
      if (members.stream().noneMatch(member -> member.id().equals(root))) {
        members.add(new AnswerField(root, "", null, nestedMembers, false, nestedConditions.get(root)));
      }
    });
    return members;
  }

  private static List<AnswerField> mergeMembers(List<AnswerField> existing, List<AnswerField> incoming) {
    List<AnswerField> merged = new ArrayList<>(existing);
    for (AnswerField candidate : incoming) {
      int index = indexOf(merged, candidate.id());
      if (index < 0) {
        merged.add(candidate);
      } else if (!candidate.members().isEmpty()) {
        AnswerField present = merged.get(index);
        merged.set(index, new AnswerField(present.id(), present.label(), present.showCondition(),
            mergeMembers(present.members(), candidate.members()), present.mandatory(),
            present.memberShowCondition(), present.type()));
      }
    }
    return merged;
  }

  private static int indexOf(List<AnswerField> fields, String id) {
    for (int index = 0; index < fields.size(); index++) {
      if (fields.get(index).id().equals(id)) {
        return index;
      }
    }
    return -1;
  }

  /**
   * The keys that show conditions of fields read from pages other than their own, which the case view must hold
   * for Manage Case to show those fields as the task list does.
   */
  public Set<String> otherPageConditionKeys() {
    return otherPageConditionKeys;
  }

  /**
   * The questions a page asks the user, in the order the page shows them.
   */
  public List<AnswerField> fieldsOf(String pageId) {
    return pageFields.getOrDefault(pageId, List.of());
  }

  /**
   * The members of a complex key that the user can answer, or empty when nothing is known about its members, in
   * which case the whole key is the user's.
   */
  public Optional<List<AnswerField>> editableMembers(String key) {
    return Optional.ofNullable(members.get(key));
  }

  /**
   * Removes the answers held under {@code keys}: the whole key, except that a complex key with known members loses
   * only the members the user can answer, at any depth, so what is worked out for the others stays. A list is one
   * answer, so it goes whole.
   */
  public void removeAnswers(ObjectNode data, Set<String> keys) {
    for (String key : keys) {
      Optional<List<AnswerField>> editable = editableMembers(key);
      JsonNode value = data.get(key);
      if (editable.isPresent() && value instanceof ObjectNode complex) {
        removeMembers(complex, editable.get());
      } else if (editable.isEmpty() || value != null && !value.isObject()) {
        data.remove(key);
      }
    }
  }

  private static void removeMembers(ObjectNode complex, List<AnswerField> editable) {
    for (AnswerField member : editable) {
      if (!member.members().isEmpty() && complex.get(member.id()) instanceof ObjectNode nested) {
        removeMembers(nested, member.members());
      } else {
        complex.remove(member.id());
      }
    }
  }

  /**
   * The part of the value of {@code key} that the user answers: for a complex with known members, only those,
   * at any depth, and never the options of a list, which are the same for any user.
   */
  public JsonNode answerOf(String key, JsonNode value) {
    if (value == null) {
      return null;
    }
    JsonNode answer = value.deepCopy();
    Optional<List<AnswerField>> editable = editableMembers(key);
    if (editable.isPresent() && answer instanceof ObjectNode complex) {
      retainMembers(complex, editable.get());
    }
    removeListOptions(answer);
    return answer;
  }

  private static void retainMembers(ObjectNode complex, List<AnswerField> editable) {
    complex.retain(editable.stream().map(AnswerField::id).toList());
    for (AnswerField member : editable) {
      if (!member.members().isEmpty() && complex.get(member.id()) instanceof ObjectNode nested) {
        retainMembers(nested, member.members());
      }
    }
  }

  private static void removeListOptions(JsonNode node) {
    if (node instanceof ObjectNode object) {
      object.remove(LIST_OPTION_KEYS);
    }
    node.forEach(EventPages::removeListOptions);
  }

  @SuppressWarnings("rawtypes")
  private static boolean isEditable(Field field) {
    DisplayContext context = field.getContext();
    return context != DisplayContext.ReadOnly && !TaskListTab.NEVER_SHOW.equals(field.getShowCondition());
  }

  /**
   * Whether the page asks the user a question: it has at least one editable key, one asked on other pages too
   * included.
   */
  public boolean isQuestionPage(String pageId) {
    return !ownedKeys(pageId).isEmpty();
  }

  /**
   * Whether the page's questions are answered in {@code data}. A page with mandatory questions that are shown is
   * answered when each has a value. A page with none, whose questions are all optional, is answered when any has a
   * value, or when {@code visited}, since leaving every optional question blank is an answer.
   */
  public boolean isAnswered(String pageId, JsonNode data, boolean visited) {
    return isAnswered(pageId, data, data, visited);
  }

  /**
   * As {@link #isAnswered(String, JsonNode, boolean)}, reading the values from {@code answers} and evaluating the
   * show conditions against {@code data}.
   */
  public boolean isAnswered(String pageId, JsonNode answers, JsonNode data, boolean visited) {
    Set<String> owned = ownedKeys(pageId);
    Tally tally = new Tally();
    fieldsOf(pageId).stream()
        .filter(field -> owned.contains(field.id()))
        .forEach(field -> tally.add(field, answers, data, data));
    if (tally.mandatory > 0) {
      return tally.missing == 0;
    }
    return tally.valued > 0 || visited;
  }

  /**
   * The mandatory questions of the page that are shown but have no value in {@code answers}, in the order the page
   * asks them, with the show conditions read against {@code data} as {@link #isAnswered} reads them. Of a complex
   * asked on several pages, only the members this page asks are its questions.
   */
  public List<AnswerField> unansweredMandatory(String pageId, JsonNode answers, JsonNode data) {
    Set<String> owned = ownedKeys(pageId);
    Tally tally = new Tally();
    pageQuestions.getOrDefault(pageId, List.of()).stream()
        .filter(field -> owned.contains(field.id()))
        .forEach(field -> tally.add(field, answers, data, data));
    return tally.unanswered;
  }

  private static final class Tally {
    private final List<AnswerField> unanswered = new ArrayList<>();
    private int mandatory;
    private int missing;
    private int valued;

    /**
     * Counts the question, whose value is read from {@code container} and whose condition is read against
     * {@code holder}, the same value in {@code data}.
     */
    void add(AnswerField field, JsonNode container, JsonNode holder, JsonNode data) {
      if (!field.isShown(holder, data)) {
        return;
      }
      JsonNode value = container == null ? null : container.get(field.id());
      if (!field.members().isEmpty() && (value == null || value.isObject())) {
        JsonNode memberHolder = holder == null ? null : holder.get(field.id());
        field.members().forEach(member -> add(member, value, memberHolder, data));
        return;
      }
      boolean filled = hasValue(value);
      if (field.mandatory()) {
        mandatory++;
        if (!filled) {
          missing++;
          unanswered.add(field);
        }
      }
      if (filled) {
        valued++;
      }
    }
  }

  /**
   * Whether the answer holds anything the user chose. The options of a list are offered, not chosen.
   */
  public static boolean hasValue(JsonNode value) {
    if (value == null || value.isNull()) {
      return false;
    }
    if (value.isTextual()) {
      return !AnswerValues.isEmpty(value);
    }
    if (value.isArray()) {
      return StreamSupport.stream(value.spliterator(), false).anyMatch(EventPages::hasValue);
    }
    if (value.isObject()) {
      return value.properties().stream()
          .filter(entry -> !LIST_OPTION_KEYS.contains(entry.getKey()))
          .anyMatch(entry -> hasValue(entry.getValue()));
    }
    return true;
  }

  /**
   * Whether the key is on a page of the event, whether or not the user can answer it there.
   */
  public boolean isEventKey(String key) {
    return fieldKeys.contains(key);
  }

  /**
   * Whether the user can answer the key on a page of the event, which is not so of a key that is only displayed or
   * worked out.
   */
  public boolean isAnswerKey(String key) {
    return answerKeys.contains(key);
  }

  /**
   * Whether the page has a show condition, so it may be hidden.
   */
  public boolean hasShowCondition(String pageId) {
    return showConditions.containsKey(pageId);
  }

  /**
   * The label the page declares with {@code pageLabel(...)}, or empty when it declares none.
   */
  public Optional<String> pageLabel(String pageId) {
    return Optional.ofNullable(pageLabels.get(pageId));
  }

  /**
   * Every key on the page, whether the user can answer it there or it is only displayed or held hidden.
   */
  public Set<String> fieldKeys(String pageId) {
    return pageId == null ? Set.of() : pageKeys.getOrDefault(pageId, Set.of());
  }

  /**
   * The editable keys of the page, which its user answers, including those shown on other pages too.
   */
  public Set<String> ownedKeys(String pageId) {
    return pageId == null ? Set.of() : ownedKeys.getOrDefault(pageId, Set.of());
  }

  /**
   * Pages whose show condition is false for {@code data}. A page whose condition cannot be understood counts as
   * shown.
   *
   * @param exceptPages pages never reported as hidden, such as the one the user is on
   */
  public Set<String> hiddenPages(JsonNode data, Set<String> exceptPages) {
    Set<String> hidden = new TreeSet<>();
    showConditions.forEach((pageId, condition) -> {
      if (!exceptPages.contains(pageId) && !ShowConditionEvaluator.isVisible(condition, data)) {
        hidden.add(pageId);
      }
    });
    return hidden;
  }

  /**
   * The keys of {@code hiddenPages} that hold answers. A key that other pages' conditions are decided by is
   * state, such as a flag a callback works out, so it stays.
   */
  public Set<String> answerKeysOf(Set<String> hiddenPages) {
    Set<String> keys = ownedKeysOf(hiddenPages);
    keys.removeAll(keysUsedInConditions);
    return keys;
  }

  /**
   * Every key the given pages own, whatever other conditions refer to it. A key shown on several pages goes only
   * when every page it is editable on is among them.
   */
  public Set<String> ownedKeysOf(Set<String> pages) {
    Set<String> keys = new HashSet<>();
    pages.forEach(page -> ownedKeys(page).stream()
        .filter(key -> ownedKeys.entrySet().stream()
            .allMatch(owner -> !owner.getValue().contains(key) || pages.contains(owner.getKey())))
        .forEach(keys::add));
    return keys;
  }

  /**
   * Pages on which at least one of {@code keys} is editable, other than {@code exceptPage}.
   */
  public Set<String> pagesOwning(Set<String> keys, String exceptPage) {
    Set<String> pages = new HashSet<>();
    ownedKeys.forEach((page, pageKeys) -> {
      if (!page.equals(exceptPage) && pageKeys.stream().anyMatch(keys::contains)) {
        pages.add(page);
      }
    });
    return pages;
  }

  private static Set<String> keysUsedIn(Map<String, String> conditions) {
    Set<String> keys = new HashSet<>();
    conditions.values().forEach(condition -> {
      try {
        ShowConditionEvaluator.fieldReferences(condition)
            .forEach(reference -> keys.add(reference.split("\\.")[0]));
      } catch (IllegalArgumentException e) {
        // an unreadable condition is treated as always true, so it decides nothing
      }
    });
    return keys;
  }
}
