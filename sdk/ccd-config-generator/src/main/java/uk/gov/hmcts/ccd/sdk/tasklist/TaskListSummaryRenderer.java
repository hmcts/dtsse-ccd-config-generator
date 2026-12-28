package uk.gov.hmcts.ccd.sdk.tasklist;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.introspect.AnnotatedMember;
import com.fasterxml.jackson.databind.introspect.BeanPropertyDefinition;
import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedElement;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import uk.gov.hmcts.ccd.sdk.api.CCD;
import uk.gov.hmcts.ccd.sdk.api.HasLabel;
import uk.gov.hmcts.ccd.sdk.tasklist.EventPages.AnswerField;
import uk.gov.hmcts.ccd.sdk.type.FieldType;
import uk.gov.hmcts.ccd.sdk.type.ListValue;
import uk.gov.hmcts.ccd.sdk.type.YesOrNo;

/**
 * Renders the answers of a task list event as GOV.UK summary lists, one for each section that has answers, in the
 * order the sections are declared.
 *
 * <p>A question is listed when its page is shown, the question itself is shown, and the answers hold a value for it.
 * Its label is the one the page asks it with, with its {@code ${field}} placeholders replaced by the answers; a
 * question with no label of its own takes the label of its page. An answer that cannot be written as plain text, such
 * as a complex answer whose members the page does not list, is left out. Everything the answers hold is HTML-escaped.
 *
 * <p>Lines carry no indentation and the output has no blank lines, so Manage Case's markdown handling leaves the
 * HTML alone.
 */
public final class TaskListSummaryRenderer {

  private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK);
  private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("d MMMM yyyy HH:mm", Locale.UK);
  private static final String LINE_BREAK = "<br>";
  private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([^}]+)}");

  private final ObjectMapper mapper;
  private final Map<JavaType, Map<String, Slot>> slotsByType = new ConcurrentHashMap<>();

  public TaskListSummaryRenderer(ObjectMapper mapper) {
    this.mapper = mapper;
  }

  /**
   * Where an answer is held in the case data and how its value is read.
   */
  private record Slot(JavaType type, boolean money, String declaredLabel, AnnotatedElement member) {
  }

  /**
   * The annotations of a member as Jackson sees them, which are those of its field, getter and setter together.
   */
  private record MemberAnnotations(AnnotatedMember member) implements AnnotatedElement {

    @Override
    public <A extends Annotation> A getAnnotation(Class<A> type) {
      return member.getAnnotation(type);
    }

    @Override
    public Annotation[] getAnnotations() {
      List<Annotation> all = new ArrayList<>();
      member.annotations().forEach(all::add);
      return all.toArray(new Annotation[0]);
    }

    @Override
    public Annotation[] getDeclaredAnnotations() {
      return getAnnotations();
    }
  }

  /**
   * A row whose label is already HTML.
   */
  private record Row(String labelHtml, String valueHtml) {
  }

  /**
   * Renders the answers of the sections that apply to {@code data}.
   *
   * @param data the case data, which decides which sections apply
   * @param answers {@code data} as JSON, which decides which questions are shown
   * @param hiddenPages the pages whose show condition is false
   * @param formatter lets the service write an answer itself: called with the field, whose ID is a complex member as
   *     {@code parent.member}, and its value; an empty result leaves it to the renderer
   * @return the summary, or an empty string when nothing has been answered
   */
  public <T> String render(TaskList<T> taskList, T data, JsonNode answers, Set<String> hiddenPages,
                           BiFunction<SummaryField, JsonNode, Optional<String>> formatter) {
    EventPages pages = taskList.getEventPages();
    Map<String, Slot> slots = slotsOf(mapper.constructType(data.getClass()));
    Set<String> listed = new HashSet<>();
    Context context = new Context(answers, formatter);

    StringBuilder html = new StringBuilder();
    for (TaskListSection<T> section : taskList.getSections()) {
      if (!section.appliesTo(data)) {
        continue;
      }
      List<Row> rows = new ArrayList<>();
      for (String pageId : section.getPageIds()) {
        if (hiddenPages.contains(pageId)) {
          continue;
        }
        for (AnswerField field : pages.fieldsOf(pageId)) {
          if (listed.contains(field.id()) || !field.isShown(answers, answers)) {
            continue;
          }
          List<Row> fieldRows = rowsOf(field, slots.get(field.id()), context, pages.pageLabel(pageId).orElse(""));
          if (!fieldRows.isEmpty()) {
            listed.add(field.id());
            rows.addAll(fieldRows);
          }
        }
      }
      if (!rows.isEmpty()) {
        html.append("<h2 class=\"govuk-heading-m\">").append(multiline(section.getTitle())).append("</h2>\n");
        html.append(listHtml(rows, "govuk-summary-list"));
      }
    }
    return html.toString();
  }

  private record Context(JsonNode answers, BiFunction<SummaryField, JsonNode, Optional<String>> formatter) {

    Optional<String> custom(String path, JsonNode value, Slot slot) {
      return custom(path, value, slot, false);
    }

    Optional<String> custom(String path, JsonNode value, Slot slot, boolean item) {
      Optional<String> text = formatter.apply(new SummaryField(path, slot == null ? null : slot.type(),
          slot == null ? null : slot.member(), item, slot != null && slot.money()), value);
      return text == null ? Optional.empty() : text;
    }
  }

  private static String multiline(String text) {
    return Html.escape(text).replace("\r\n", "\n").replace("\r", "\n").replace("\n", LINE_BREAK);
  }

  private List<Row> rowsOf(AnswerField field, Slot slot, Context context, String fallbackLabel) {
    JsonNode value = context.answers().get(field.id());
    if (AnswerValues.isEmpty(value)) {
      return List.of();
    }
    Optional<String> custom = context.custom(field.id(), value, slot);
    if (custom.isEmpty() && slot == null) {
      return List.of();
    }
    if (custom.isEmpty() && field.label().isBlank() && value.isObject() && !isKnownObject(value)
        && !field.members().isEmpty()) {
      return memberRows(slot.type(), value, field.members(), context, field.id());
    }
    String valueHtml = custom.isPresent() ? multiline(custom.get())
        : valueHtml(slot, value, field.members(), context, field.id());
    if (valueHtml == null || valueHtml.isBlank()) {
      return List.of();
    }
    String label = labelHtml(field.label(), context.answers());
    if (label == null) {
      label = labelHtml(slot == null ? "" : slot.declaredLabel(), context.answers());
    }
    return List.of(new Row(label == null ? multiline(fallbackLabel) : label, valueHtml));
  }

  /**
   * The label as HTML with its ${field} placeholders replaced by the answers, or null when it is blank or a
   * placeholder has no answer.
   */
  private static String labelHtml(String label, JsonNode answers) {
    if (label.isBlank()) {
      return null;
    }
    StringBuilder html = new StringBuilder();
    Matcher matcher = PLACEHOLDER.matcher(label);
    int end = 0;
    while (matcher.find()) {
      JsonNode value = answers.get(matcher.group(1));
      if (AnswerValues.isEmpty(value) || !value.isValueNode()) {
        return null;
      }
      html.append(multiline(label.substring(end, matcher.start()))).append(multiline(value.asText()));
      end = matcher.end();
    }
    return html.append(multiline(label.substring(end))).toString();
  }

  private List<Row> memberRows(JavaType type, JsonNode complex, List<AnswerField> members, Context context,
                               String path) {
    Map<String, Slot> memberSlots = slotsOf(type);
    List<Row> rows = new ArrayList<>();
    for (AnswerField member : members) {
      Slot slot = memberSlots.get(member.id());
      JsonNode value = complex.get(member.id());
      String memberPath = path + "." + member.id();
      if (!member.isShown(complex, context.answers()) || AnswerValues.isEmpty(value)) {
        continue;
      }
      Optional<String> custom = context.custom(memberPath, value, slot);
      if (slot == null && custom.isEmpty()) {
        continue;
      }
      String label = labelHtml(member.label(), context.answers());
      if (label == null && slot != null) {
        label = labelHtml(slot.declaredLabel(), context.answers());
      }
      if (custom.isEmpty() && label == null && value.isObject() && !isKnownObject(value)
          && !member.members().isEmpty()) {
        rows.addAll(memberRows(slot.type(), value, member.members(), context, memberPath));
        continue;
      }
      if (label == null) {
        continue;
      }
      String valueHtml = custom.isPresent() ? multiline(custom.get())
          : valueHtml(slot, value, member.members(), context, memberPath);
      if (valueHtml != null && !valueHtml.isBlank()) {
        rows.add(new Row(label, valueHtml));
      }
    }
    return rows;
  }

  /**
   * The value as HTML, or null when it cannot be written cleanly.
   */
  private String valueHtml(Slot slot, JsonNode value, List<AnswerField> members, Context context, String path) {
    if (value.isArray()) {
      return itemsHtml(slot, value, members, context, path);
    }
    if (value.isObject()) {
      String known = knownObjectText(value);
      if (known != null) {
        return known;
      }
      if (members.isEmpty()) {
        return null;
      }
      List<Row> rows = memberRows(slot.type(), value, members, context, path);
      return rows.isEmpty() ? null : listHtml(rows, "govuk-summary-list govuk-summary-list--no-border");
    }
    return leafText(slot, value);
  }

  private String itemsHtml(Slot slot, JsonNode items, List<AnswerField> members, Context context, String path) {
    JavaType itemType = slot.type().getContentType();
    if (itemType == null) {
      return null;
    }
    boolean wrapped = itemType.hasRawClass(ListValue.class);
    JavaType elementType = wrapped ? itemType.containedType(0) : itemType;
    if (elementType == null) {
      return null;
    }
    Slot itemSlot = new Slot(elementType, slot.money(), "", slot.member());
    List<String> parts = new ArrayList<>();
    for (JsonNode item : inListOrder(items, elementType, wrapped)) {
      JsonNode element = wrapped ? item.get("value") : item;
      if (AnswerValues.isEmpty(element)) {
        continue;
      }
      Optional<String> custom = context.custom(path, element, itemSlot, true);
      String part = custom.isPresent() ? multiline(custom.get())
          : valueHtml(itemSlot, element, members, context, path);
      if (part != null && !part.isBlank()) {
        parts.add(part);
      }
    }
    if (parts.isEmpty()) {
      return null;
    }
    if (parts.stream().noneMatch(part -> part.startsWith("<dl"))) {
      return String.join(LINE_BREAK, parts);
    }
    StringBuilder blocks = new StringBuilder();
    parts.forEach(part -> blocks.append(part.startsWith("<dl") ? part : "<p class=\"govuk-body\">" + part + "</p>\n"));
    return blocks.toString();
  }

  /**
   * The choices of a multi-select list in the order the list offers them, which is the order of the enum's constants,
   * as the answer can come from a set. Anything else keeps its order.
   */
  private List<JsonNode> inListOrder(JsonNode items, JavaType elementType, boolean wrapped) {
    List<JsonNode> ordered = new ArrayList<>();
    items.forEach(ordered::add);
    Class<?> raw = elementType.getRawClass();
    if (wrapped || !raw.isEnum() || !ordered.stream().allMatch(JsonNode::isTextual)) {
      return ordered;
    }
    Map<JsonNode, Integer> ordinals = new HashMap<>();
    try {
      ordered.forEach(item -> ordinals.put(item, ((Enum<?>) mapper.convertValue(item, raw)).ordinal()));
    } catch (IllegalArgumentException e) {
      return ordered;
    }
    ordered.sort(Comparator.comparing(ordinals::get));
    return ordered;
  }

  private static boolean isKnownObject(JsonNode value) {
    return value.has("document_filename") || SummaryValues.isAddress(value)
        || value.has("value") && (value.has("list_items") || value.has("listItems"));
  }

  private String knownObjectText(JsonNode value) {
    if (value.has("document_filename")) {
      return multiline(value.get("document_filename").asText());
    }
    if (SummaryValues.isAddress(value)) {
      List<String> parts = new ArrayList<>();
      for (String part : SummaryValues.ADDRESS_PARTS) {
        JsonNode line = value.get(part);
        if (!AnswerValues.isEmpty(line)) {
          parts.add(multiline(line.asText().strip()));
        }
      }
      return parts.isEmpty() ? null : String.join(", ", parts);
    }
    if (value.has("value") && (value.has("list_items") || value.has("listItems"))) {
      return chosenLabels(value.get("value"));
    }
    return null;
  }

  private String chosenLabels(JsonNode chosen) {
    List<String> labels = new ArrayList<>();
    if (chosen == null || chosen.isNull()) {
      return null;
    }
    if (chosen.isArray()) {
      chosen.forEach(element -> labels.add(labelOf(element)));
    } else {
      labels.add(labelOf(chosen));
    }
    labels.removeIf(String::isBlank);
    return labels.isEmpty() ? null : String.join(LINE_BREAK, labels);
  }

  private static String labelOf(JsonNode element) {
    JsonNode label = element.isObject() ? element.get("label") : element;
    return label == null || label.isNull() ? "" : multiline(label.asText());
  }

  private String leafText(Slot slot, JsonNode value) {
    Class<?> raw = slot.type().getRawClass();
    String text = value.asText();
    try {
      if (slot.money()) {
        BigDecimal pounds = new BigDecimal(text).movePointLeft(2);
        DecimalFormat pounds2dp = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.UK));
        return multiline("£" + pounds2dp.format(pounds));
      }
      if (raw == YesOrNo.class || raw == Boolean.class || raw == boolean.class) {
        return "yes".equalsIgnoreCase(text) || "true".equalsIgnoreCase(text) ? "Yes" : "No";
      }
      if (raw.isEnum()) {
        return multiline(enumLabel(mapper.convertValue(value, raw)));
      }
      if (raw == LocalDate.class) {
        return LocalDate.parse(text).format(DATE);
      }
      if (raw == LocalDateTime.class) {
        return LocalDateTime.parse(text).format(DATE_TIME);
      }
    } catch (DateTimeParseException | IllegalArgumentException e) {
      return multiline(text);
    }
    return multiline(text);
  }

  /**
   * The constant's label as the definition's fixed list holds it: from {@link HasLabel}, otherwise the constant's
   * {@code @CCD} label, otherwise its {@code @CCD} hint.
   */
  private static String enumLabel(Object constant) {
    if (constant instanceof HasLabel hasLabel && hasLabel.getLabel() != null) {
      return hasLabel.getLabel();
    }
    CCD annotation = constantAnnotation((Enum<?>) constant);
    if (annotation != null && !annotation.label().isBlank()) {
      return annotation.label();
    }
    if (annotation != null && !annotation.hint().isBlank()) {
      return annotation.hint();
    }
    String name = ((Enum<?>) constant).name().replace('_', ' ').toLowerCase(Locale.UK);
    return Character.toUpperCase(name.charAt(0)) + name.substring(1);
  }

  private static CCD constantAnnotation(Enum<?> constant) {
    try {
      return constant.getDeclaringClass().getField(constant.name()).getAnnotation(CCD.class);
    } catch (NoSuchFieldException e) {
      return null;
    }
  }

  private static String listHtml(List<Row> rows, String classes) {
    StringBuilder html = new StringBuilder("<dl class=\"" + classes + "\">\n");
    rows.forEach(row -> html
        .append("<div class=\"govuk-summary-list__row\">\n")
        .append("<dt class=\"govuk-summary-list__key\">").append(row.labelHtml()).append("</dt>\n")
        .append("<dd class=\"govuk-summary-list__value\">").append(row.valueHtml()).append("</dd>\n")
        .append("</div>\n"));
    return html.append("</dl>\n").toString();
  }

  private Map<String, Slot> slotsOf(JavaType type) {
    return slotsByType.computeIfAbsent(type, key -> {
      Map<String, Slot> slots = new HashMap<>();
      collectSlots(key, "", slots);
      return slots;
    });
  }

  /**
   * The keys a type's properties have in JSON, where the properties of an unwrapped object appear flat with their
   * prefix.
   */
  private void collectSlots(JavaType type, String prefix, Map<String, Slot> slots) {
    BeanDescription description = mapper.getSerializationConfig().introspect(type);
    for (BeanPropertyDefinition property : description.findProperties()) {
      AnnotatedMember accessor = property.getAccessor();
      if (accessor == null) {
        continue;
      }
      JsonUnwrapped unwrapped = accessor.getAnnotation(JsonUnwrapped.class);
      if (unwrapped != null && unwrapped.enabled()) {
        collectSlots(property.getPrimaryType(), prefix + unwrapped.prefix(), slots);
      } else {
        CCD ccd = accessor.getAnnotation(CCD.class);
        slots.put(prefix + property.getName(), new Slot(property.getPrimaryType(),
            ccd != null && ccd.typeOverride() == FieldType.MoneyGBP, ccd == null ? "" : ccd.label(),
            new MemberAnnotations(accessor)));
      }
    }
  }
}
