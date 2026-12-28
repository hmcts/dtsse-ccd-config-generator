package uk.gov.hmcts.ccd.sdk.tasklist;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import org.junit.Before;
import org.junit.Test;
import uk.gov.hmcts.ccd.sdk.tasklist.EventPages.AnswerField;

public class TaskListSummaryRendererTest {

  private static final ObjectMapper MAPPER = new ObjectMapper().registerModule(new JavaTimeModule());

  private final TaskListSummaryRenderer underTest = new TaskListSummaryRenderer(MAPPER);
  private final Map<String, List<AnswerField>> pageFields = new HashMap<>();
  private final Map<String, String> pageLabels = new HashMap<>();
  private final List<TaskListSection<SummaryCase>> sections = new ArrayList<>();
  private Set<String> hiddenPages = Set.of();
  private BiFunction<SummaryField, com.fasterxml.jackson.databind.JsonNode, Optional<String>> formatter =
      (field, value) -> Optional.empty();
  private ObjectNode answers;

  @Before
  public void setUp() {
    answers = MAPPER.createObjectNode();
  }

  @Test
  public void groupsAnswersBySectionInOrderUnderTheSectionTitle() {
    section("one", "First section", "pageA");
    section("two", "Second section", "pageB");
    field("pageA", "yesOrNo", "Do you claim rent?");
    field("pageB", "text", "Anything else?");
    answers.put("yesOrNo", "Yes");
    answers.put("text", "Lost");

    String html = render();

    assertThat(html.indexOf("First section")).isNotNegative().isLessThan(html.indexOf("Second section"));
    assertThat(html).contains(row("Do you claim rent?", "Yes")).contains(row("Anything else?", "Lost"))
        .contains("govuk-summary-list");
  }

  @Test
  public void leavesOutSectionsAndQuestionsWithNoAnswer() {
    section("one", "First section", "pageA");
    section("two", "Empty section", "pageB");
    field("pageA", "yesOrNo", "Rent?");
    field("pageB", "text", "Why?");
    answers.put("yesOrNo", "No");

    assertThat(render()).contains("First section").doesNotContain("Empty section").doesNotContain("Why?");
  }

  @Test
  public void leavesOutHiddenPagesAndQuestionsWhoseShowConditionIsFalse() {
    section("one", "Section", "pageA", "pageB");
    field("pageA", "yesOrNo", "Rent?");
    field("pageB", "text", "Hidden page question");
    pageFields.get("pageA").add(new AnswerField("frequency", "Hidden question", "yesOrNo=\"Yes\"", List.of()));
    hiddenPages = Set.of("pageB");
    answers.put("yesOrNo", "No");
    answers.put("text", "Lost");
    answers.put("frequency", "FORTNIGHTLY");

    assertThat(render()).contains("Rent?").doesNotContain("Hidden page question").doesNotContain("Hidden question");
  }

  @Test
  public void leavesOutSectionsThatDoNotApply() {
    var section = TaskListSection.<SummaryCase>builder("one", "Section").appliesWhen(data -> false).build();
    section.addPage("page");
    sections.add(section);
    field("page", "yesOrNo", "Rent?");
    answers.put("yesOrNo", "Yes");

    assertThat(render()).isEmpty();
  }

  @Test
  public void listsAQuestionShownOnTwoPagesOnce() {
    section("one", "Section", "pageA", "pageB");
    field("pageA", "yesOrNo", "Rent?");
    field("pageB", "yesOrNo", "Rent?");
    answers.put("yesOrNo", "Yes");

    assertThat(render().split("Rent\\?", -1)).hasSize(2);
  }

  @Test
  public void formatsEachTypeOfAnswer() {
    section("one", "Section", "page");
    field("page", "yesOrNo", "Yes or no");
    field("page", "frequency", "Enum");
    field("page", "reason", "Enum with a label");
    field("page", "date", "Date");
    field("page", "rent", "Money");
    field("page", "address", "Address");
    field("page", "chosen", "Dynamic list");
    field("page", "reasons", "Several");
    field("page", "documents", "Documents");
    answers.put("yesOrNo", "No");
    answers.put("frequency", "FORTNIGHTLY");
    answers.put("reason", "SUSPENSION");
    answers.put("date", "2026-03-07");
    answers.put("rent", "125050");
    answers.putObject("address").put("AddressLine1", "1 High Street").put("PostTown", "Leeds")
        .put("PostCode", "LS1 1AA");
    ObjectNode chosen = answers.putObject("chosen");
    chosen.putObject("value").put("code", "OTHER").put("label", "Other landlord");
    chosen.putArray("list_items");
    answers.putArray("reasons").add("DEMOTION").add("SUSPENSION");
    answers.putArray("documents").addObject().putObject("value")
        .put("document_url", "http://dm/doc").put("document_filename", "agreement.pdf");

    String html = render();

    assertThat(html)
        .contains(row("Yes or no", "No"))
        .contains(row("Enum", "Fortnightly"))
        .contains(row("Enum with a label", "Suspension of right to buy"))
        .contains(row("Date", "7 March 2026"))
        .contains(row("Money", "£1,250.50"))
        .contains(row("Address", "1 High Street, Leeds, LS1 1AA"))
        .contains(row("Dynamic list", "Other landlord"))
        .contains(row("Several", "Demotion of tenancy<br>Suspension of right to buy"))
        .contains(row("Documents", "agreement.pdf"))
        .doesNotContain("http://dm/doc")
        .doesNotContain("{");
  }

  @Test
  public void givesTheFormatterTheTypeAndMemberOfAnAnswer() {
    section("one", "Section", "page");
    field("page", "rent", "Money");
    answers.put("rent", "125050");
    List<SummaryField> asked = new ArrayList<>();
    formatter = (field, value) -> {
      asked.add(field);
      return Optional.empty();
    };

    render();

    assertThat(asked).hasSize(1);
    assertThat(asked.get(0).money()).isTrue();
    assertThat(asked.get(0).type().getRawClass()).isEqualTo(String.class);
    assertThat(asked.get(0).member().getAnnotation(uk.gov.hmcts.ccd.sdk.api.CCD.class).typeOverride())
        .isEqualTo(uk.gov.hmcts.ccd.sdk.type.FieldType.MoneyGBP);
  }

  @Test
  public void theItemsOfAMoneyCollectionAreMoney() {
    section("one", "Section", "page");
    field("page", "rents", "Rents");
    answers.putArray("rents").add("125050").add("2000");
    List<SummaryField> asked = new ArrayList<>();
    formatter = (field, value) -> {
      asked.add(field);
      return Optional.empty();
    };

    assertThat(render()).contains(row("Rents", "£1,250.50<br>£20.00"));
    assertThat(asked).filteredOn(SummaryField::item).extracting(SummaryField::money).containsExactly(true, true);
  }

  @Test
  public void onlyAMoneyMemberIsFlaggedAsMoney() {
    section("one", "Section", "page");
    field("page", "text", "Text");
    answers.put("text", "raw");
    List<SummaryField> asked = new ArrayList<>();
    formatter = (field, value) -> {
      asked.add(field);
      return Optional.empty();
    };

    render();

    assertThat(asked).extracting(SummaryField::money).containsExactly(false);
  }

  @Test
  public void asksTheFormatterAboutEachValueOfACollection() {
    section("one", "Section", "page");
    field("page", "reasons", "Several");
    answers.putArray("reasons").add("DEMOTION").add("SUSPENSION");
    List<SummaryField> asked = new ArrayList<>();
    formatter = (field, value) -> {
      asked.add(field);
      return value.isTextual() && value.asText().equals("DEMOTION") ? Optional.of("Written by the service")
          : Optional.empty();
    };

    assertThat(render()).contains(row("Several", "Written by the service<br>Suspension of right to buy"));
    assertThat(asked).extracting(SummaryField::id).containsOnly("reasons");
    assertThat(asked).filteredOn(field -> field.type().isEnumType()).hasSize(2);
    assertThat(asked.get(0).member()).isNotNull();
  }

  @Test
  public void asksTheFormatterAboutEachObjectItemOfACollectionAndFallsBackWhenItIsEmpty() {
    section("one", "Section", "page");
    field("page", "addresses", "Addresses");
    var addresses = answers.putArray("addresses");
    addresses.addObject().putObject("value").put("AddressLine1", "1 High Street").put("PostTown", "Leeds");
    addresses.addObject().putObject("value").put("AddressLine1", "2 Low Road").put("PostTown", "York");
    formatter = (field, value) -> SummaryValues.isAddress(value) && value.get("PostTown").asText().equals("Leeds")
        ? Optional.of("Written: " + value.get("AddressLine1").asText()) : Optional.empty();

    assertThat(render()).contains(row("Addresses", "Written: 1 High Street<br>2 Low Road, York"));
  }

  @Test
  public void tellsTheFormatterAnItemOfACollectionFromTheWholeCollection() {
    section("one", "Section", "page");
    field("page", "addresses", "Addresses");
    var addresses = answers.putArray("addresses");
    addresses.addObject().putObject("value").put("AddressLine1", "1 High Street");
    addresses.addObject().putObject("value").put("AddressLine1", "2 Low Road");
    List<String> asked = new ArrayList<>();
    formatter = (field, value) -> {
      asked.add(field.id() + (field.item() ? "[item]" : ""));
      return Optional.empty();
    };

    render();

    assertThat(asked).containsExactly("addresses", "addresses[item]", "addresses[item]");
  }

  @Test
  public void separatesCustomItemsFromEachOtherAndFromNestedLists() {
    section("one", "Section", "page");
    pageFields.computeIfAbsent("page", page -> new ArrayList<>()).add(new AnswerField("detailsList", "Details", null,
        List.of(new AnswerField("reasons", "Reasons", null, List.of()))));
    var items = answers.putArray("detailsList");
    items.addObject().putObject("value").put("reasons", "first");
    items.addObject().putObject("value").put("reasons", "second");
    items.addObject().putObject("value").put("reasons", "third");
    formatter = (field, value) -> field.item() && !value.get("reasons").asText().equals("third")
        ? Optional.of("Custom " + value.get("reasons").asText()) : Optional.empty();

    String html = render();

    assertThat(html).contains("<p class=\"govuk-body\">Custom first</p>\n<p class=\"govuk-body\">Custom second</p>\n<dl");
    assertThat(html).doesNotContain("Custom firstCustom");

    formatter = (field, value) -> field.item() ? Optional.of("Custom " + value.get("reasons").asText())
        : Optional.empty();
    assertThat(render()).contains("Custom first<br>Custom second<br>Custom third");
  }

  @Test
  public void showsOneLineForEachItemOfACollection() {
    section("one", "Section", "page");
    field("page", "documents", "Documents");
    var documents = answers.putArray("documents");
    documents.addObject().putObject("value").put("document_filename", "a.pdf");
    documents.addObject().putObject("value").put("document_filename", "b.pdf");

    assertThat(render()).contains(row("Documents", "a.pdf<br>b.pdf"));
  }

  @Test
  public void showsTheMembersOfAComplexAnswerWithNoLabelOfItsOwnAsRows() {
    section("one", "Section", "page");
    pageFields.computeIfAbsent("page", page -> new ArrayList<>()).add(new AnswerField("details", "", null,
        List.of(new AnswerField("hasReasons", "Any other information?", null, List.of()),
            new AnswerField("reasons", "Additional reasons", null, List.of()),
            new AnswerField("declared", "", null, List.of()))));
    answers.putObject("details").put("hasReasons", "Yes").put("reasons", "Because").put("declared", "Declared");

    assertThat(render()).contains(row("Any other information?", "Yes")).contains(row("Additional reasons", "Because"))
        .contains(row("Declared label", "Declared"));
  }

  @Test
  public void leavesOutAMemberWhoseShowConditionIsFalse() {
    section("one", "Section", "page");
    pageFields.computeIfAbsent("page", page -> new ArrayList<>()).add(new AnswerField("details", "", null,
        List.of(new AnswerField("hasReasons", "Any other information?", null, List.of()),
            new AnswerField("reasons", "Additional reasons", "yesOrNo=\"Yes\"", List.of()))));
    answers.putObject("details").put("hasReasons", "No").put("reasons", "Because");
    answers.put("yesOrNo", "No");

    assertThat(render()).contains(row("Any other information?", "No")).doesNotContain("Additional reasons");
  }

  @Test
  public void nestsTheMembersOfAComplexAnswerThatHasALabel() {
    section("one", "Section", "page");
    pageFields.computeIfAbsent("page", page -> new ArrayList<>()).add(new AnswerField("details", "More reasons", null,
        List.of(new AnswerField("reasons", "Additional reasons", null, List.of()))));
    answers.putObject("details").put("reasons", "Because");

    assertThat(render()).contains("More reasons")
        .contains("<dd class=\"govuk-summary-list__value\"><dl class=\"govuk-summary-list "
            + "govuk-summary-list--no-border\">")
        .contains(row("Additional reasons", "Because"));
  }

  @Test
  public void showsAComplexMemberOfAComplexAsItsOwnRows() {
    section("one", "Section", "page");
    AnswerField address = new AnswerField("correspondenceAddress", "", null, List.of(
        new AnswerField("AddressLine1", "Building and street", null, List.of())));
    pageFields.computeIfAbsent("page", page -> new ArrayList<>()).add(new AnswerField("details", "", null,
        List.of(new AnswerField("reasons", "Reasons", null, List.of()), address)));
    ObjectNode details = answers.putObject("details");
    details.put("reasons", "Because");
    details.putObject("correspondenceAddress").put("AddressLine1", "1 High Street").put("PostTown", "Leeds");

    assertThat(render()).contains(row("Reasons", "Because")).contains(row("Correspondence address", "1 High Street, Leeds"));
  }

  @Test
  public void aComplexThatMerelyHasAPostCodeMemberIsShownAsRowsNotAsAnAddress() {
    section("one", "Section", "page");
    pageFields.computeIfAbsent("page", page -> new ArrayList<>()).add(new AnswerField("details", "", null,
        List.of(new AnswerField("PostCode", "Post code", null, List.of()),
            new AnswerField("Name", "Name", null, List.of()))));
    answers.putObject("details").put("PostCode", "LS1 1AA").put("Name", "Ada");

    assertThat(render()).contains(row("Post code", "LS1 1AA")).contains(row("Name", "Ada"));
  }

  @Test
  public void anAddressWithOnlyAddressMembersIsShownOnOneLine() {
    section("one", "Section", "page");
    field("page", "address", "Address");
    answers.putObject("address").put("PostCode", "LS1 1AA").put("Country", "UK");

    assertThat(render()).contains(row("Address", "LS1 1AA, UK"));
  }

  @Test
  public void leavesOutAComplexAnswerWhenNoMembersAreListed() {
    section("one", "Section", "page");
    field("page", "details", "Details");
    answers.putObject("details").put("reasons", "Because");

    assertThat(render()).isEmpty();
  }

  @Test
  public void escapesSectionTitlesLabelsAndValues() {
    section("one", "Tom & <Jerry>", "page");
    field("page", "text", "Why <b>not</b>?");
    answers.put("text", "<script>alert(\"x\")</script>\nsecond & line");

    assertThat(render())
        .contains("Tom &amp; &lt;Jerry&gt;")
        .contains("Why &lt;b&gt;not&lt;/b&gt;?")
        .contains("&lt;script&gt;alert(&quot;x&quot;)&lt;/script&gt;<br>second &amp; line")
        .doesNotContain("<script>")
        .doesNotContain("<b>");
  }

  @Test
  public void substitutesPlaceholdersInLabelsFromTheAnswersAndEscapesThem() {
    section("one", "Section", "page");
    field("page", "yesOrNo", "Is it about ${text} circumstances?");
    answers.put("yesOrNo", "Yes");
    answers.put("text", "Tom & <b>Jerry</b>");

    assertThat(render()).contains("Is it about Tom &amp; &lt;b&gt;Jerry&lt;/b&gt; circumstances?")
        .doesNotContain("${");
  }

  @Test
  public void usesThePageLabelWhenAPlaceholderHasNoAnswerOrAQuestionHasNoLabel() {
    section("one", "Section", "page");
    field("page", "yesOrNo", "Is it about ${text} circumstances?");
    field("page", "frequency", " ");
    pageLabels.put("page", "Circumstances");
    answers.put("yesOrNo", "Yes");
    answers.put("frequency", "FORTNIGHTLY");

    assertThat(render()).contains(row("Circumstances", "Yes")).contains(row("Circumstances", "Fortnightly"))
        .doesNotContain("${");
  }

  @Test
  public void aQuestionWithNoLabelOnThePageTakesTheLabelItsFieldDeclaresBeforeThePageLabel() {
    section("one", "Section", "page");
    field("page", "serviceAddress", "");
    pageLabels.put("page", "Contact preferences");
    answers.putObject("serviceAddress").put("AddressLine1", "10 Downing Street").put("PostTown", "London");

    assertThat(render()).contains(row("Enter address details", "10 Downing Street, London"))
        .doesNotContain("Contact preferences");
  }

  @Test
  public void writesTheChoicesOfAListAsThePageLabelsThemAndInThePageOrder() {
    section("one", "Section", "page");
    field("page", "grounds", "What are your grounds for possession?");
    answers.putArray("grounds").add("PERSISTENT_GROUND11").add("SERIOUS_GROUND8");

    assertThat(render()).contains(row("What are your grounds for possession?",
        "Serious rent arrears (ground 8)<br>Persistent delay in paying rent (ground 11)"));
  }

  @Test
  public void letsTheServiceFormatAFieldAndEscapesWhatItReturns() {
    section("one", "Section", "page");
    field("page", "text", "Text");
    field("page", "date", "Date");
    answers.put("text", "raw");
    answers.put("date", "2026-03-07");
    formatter = (field, value) -> field.id().equals("text") ? Optional.of("<i>line one</i>\nline two") : Optional.empty();

    assertThat(render()).contains(row("Text", "&lt;i&gt;line one&lt;/i&gt;<br>line two"))
        .contains(row("Date", "7 March 2026"));
  }

  @Test
  public void givesTheFormatterAComplexMemberAsParentDotMember() {
    section("one", "Section", "page");
    pageFields.computeIfAbsent("page", page -> new ArrayList<>()).add(new AnswerField("details", "", null,
        List.of(new AnswerField("reasons", "Reasons", null, List.of()))));
    answers.putObject("details").put("reasons", "Because");
    List<String> asked = new ArrayList<>();
    formatter = (field, value) -> {
      asked.add(field.id());
      return field.id().equals("details.reasons") ? Optional.of("Formatted") : Optional.empty();
    };

    assertThat(render()).contains(row("Reasons", "Formatted"));
    assertThat(asked).contains("details", "details.reasons");
  }

  @Test
  public void rendersNothingWhenNothingIsAnswered() {
    section("one", "Section", "page");
    field("page", "yesOrNo", "Rent?");

    assertThat(render()).isEmpty();
  }

  @Test
  public void newlinesInLabelsAndSubstitutedAnswersNeverLeaveABlankLineOrALiveMarkdownLink() {
    String hostile = "first\n\n[link](https://x)\r\n\r\nlast";
    section("one", hostile, "page");
    field("page", "yesOrNo", "Label " + hostile + " ");
    field("page", "frequency", " ");
    pageLabels.put("page", hostile);
    answers.put("yesOrNo", "Yes");
    answers.put("frequency", "FORTNIGHTLY");
    answers.put("text", hostile);

    String html = render();

    assertThat(html).contains("[link](https://x)");
    assertThat(html.lines()).isNotEmpty().allSatisfy(line -> assertThat(line).isNotBlank().startsWith("<"));
  }

  @Test
  public void hasNoIndentationOrBlankLinesSoManageCaseLeavesTheHtmlAlone() {
    section("one", "Section", "page");
    field("page", "yesOrNo", "Rent?");
    answers.put("yesOrNo", "Yes");

    assertThat(render().lines()).isNotEmpty()
        .allSatisfy(line -> assertThat(line).isNotBlank().doesNotStartWith(" "));
  }

  private String render() {
    var builder = new TaskListBuilder().tab("tab");
    var taskList = new TaskList<SummaryCase>("claim", builder, sections,
        () -> new EventPages(Map.of(), Map.of(), Map.of(), pageFields, Set.of(), null, pageLabels));
    return underTest.render(taskList, new SummaryCase(), answers, hiddenPages, formatter);
  }

  private void section(String id, String title, String... pageIds) {
    TaskListSection<SummaryCase> section = TaskListSection.<SummaryCase>builder(id, title).build();
    for (String pageId : pageIds) {
      section.addPage(pageId);
    }
    sections.add(section);
  }

  private void field(String page, String id, String label) {
    pageFields.computeIfAbsent(page, key -> new ArrayList<>()).add(new AnswerField(id, label, null, List.of()));
  }

  private static String row(String label, String valueHtml) {
    return "<dt class=\"govuk-summary-list__key\">" + label + "</dt>\n"
        + "<dd class=\"govuk-summary-list__value\">" + valueHtml + "</dd>";
  }
}
