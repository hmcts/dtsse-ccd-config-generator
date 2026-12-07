package uk.gov.hmcts.ccd.sdk.generator;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.common.collect.Maps;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.assertj.core.util.Lists;
import org.junit.Test;
import uk.gov.hmcts.ccd.sdk.api.CCD;
import uk.gov.hmcts.ccd.sdk.api.Label;
import uk.gov.hmcts.ccd.sdk.generator.JsonUtils.OverwriteSpecific;

public class JsonUtilsTest {

  @Test
  public void setsOverwriteFields() {
    Map<String, Object> existing = Maps.newHashMap(Map.of(
        "id", "foo",
          "type", "int",
        "label", "bar" ));

    Map<String, Object> generated = Maps.newHashMap(Map.of(
        "id", "foo",
        "type", "string",
        "new", "value",
        "label", "baz" ));

    Map<String, Object> expected = Maps.newHashMap(Map.of(
        "id", "foo",
        "type", "string",
        "new", "value",
        "label", "bar" ));

    List<Map<String, Object>> result = JsonUtils
        .mergeInto(Lists.newArrayList(existing), Lists.newArrayList(generated),
            new OverwriteSpecific(Set.of("type")), "id");

    assertThat(result).containsExactly(expected);

  }

  @Test
  public void matchesAKeyPutWithANullValueOnlyAgainstAnotherNull() {
    Map<String, Object> unscoped = Maps.newHashMap();
    unscoped.put("name", "party");
    unscoped.put("collection", null);
    Map<String, Object> unscopedAgain = Maps.newHashMap(unscoped);
    Map<String, Object> scoped = Maps.newHashMap(Map.of("name", "party", "collection", "applicants"));

    List<Map<String, Object>> result = JsonUtils
        .mergeInto(Lists.newArrayList(unscoped), Lists.newArrayList(unscopedAgain, scoped),
            new JsonUtils.AddMissing(), "name", "collection");

    assertThat(result).hasSize(2);
  }

  @Test
  public void keepsRowsApartOnALaterKeyWhenAnEarlierKeyIsAbsentOnBoth() {
    Map<String, Object> first = Maps.newHashMap(Map.of("id", "applicant", "element", "firstName"));
    Map<String, Object> second = Maps.newHashMap(Map.of("id", "applicant", "element", "lastName"));

    List<Map<String, Object>> result = JsonUtils
        .mergeInto(Lists.newArrayList(first), Lists.newArrayList(second),
            new JsonUtils.AddMissing(), "id", "role", "element");

    assertThat(result).containsExactly(
        Map.of("id", "applicant", "element", "firstName"),
        Map.of("id", "applicant", "element", "lastName"));
  }

  @Test
  public void mergesRowsWhoseKeysAllMatchWithOneAbsentOnBoth() {
    Map<String, Object> existing = Maps.newHashMap(Map.of("id", "applicant", "element", "firstName"));
    Map<String, Object> generated = Maps.newHashMap(Map.of(
        "id", "applicant", "element", "firstName", "label", "First name"));

    List<Map<String, Object>> result = JsonUtils
        .mergeInto(Lists.newArrayList(existing), Lists.newArrayList(generated),
            new JsonUtils.AddMissing(), "id", "role", "element");

    assertThat(result).containsExactly(
        Map.of("id", "applicant", "element", "firstName", "label", "First name"));
  }

  @Test
  public void helperConvertersAndCaseRows() {
    assertThat(JsonUtils.yesNo(true)).isEqualTo("Yes");
    assertThat(JsonUtils.yesNo(false)).isEqualTo("No");
    assertThat(JsonUtils.yn(true)).isEqualTo("Y");
    assertThat(JsonUtils.nullToEmpty(null)).isEmpty();
    assertThat(JsonUtils.nullToEmpty("x")).isEqualTo("x");

    Map<String, Object> yn = Maps.newHashMap();
    JsonUtils.putYn(yn, "flag", false);
    assertThat(yn).containsEntry("flag", "N");

    assertThat(JsonUtils.caseRow("CT")).containsEntry("CaseTypeID", "CT");
    assertThat(JsonUtils.caseRow("CT", "02/02/2020")).containsEntry("LiveFrom", "02/02/2020");
    assertThat(JsonUtils.getField("Field1")).containsEntry("ID", "Field1");
  }

  @Test
  public void applyCcdAndLabelAnnotations() {
    Map<String, Object> target = Maps.newHashMap();
    JsonUtils.applyCcdAnnotation(target, null);
    assertThat(target).isEmpty();

    CCD ccd = Annotated.class.getAnnotation(CCD.class);
    JsonUtils.applyCcdAnnotation(target, ccd);
    assertThat(target)
        .containsEntry("Label", "Name")
        .containsEntry("HintText", "Hint")
        .containsEntry("RegularExpression", ".*")
        .containsEntry("ShowSummaryContentOption", "Y")
        .containsEntry("Searchable", "N")
        .containsEntry("FieldShowCondition", "a=\"b\"")
        .containsEntry("DisplayOrder", 3)
        .containsEntry("CategoryID", "cat")
        .containsEntry("Min", 1)
        .containsEntry("Max", 9)
        .containsEntry("RetainHiddenValue", "Y");

    Map<String, Object> defaults = Maps.newHashMap();
    JsonUtils.ensureDefaultLabel(defaults);
    assertThat(defaults).containsEntry("Label", " ");

    List<Map<String, Object>> fields = Lists.newArrayList();
    JsonUtils.applyLabelAnnotation(fields, "CT", null);
    assertThat(fields).isEmpty();
    Label label = Annotated.class.getAnnotation(Label.class);
    JsonUtils.applyLabelAnnotation(fields, "CT", label);
    assertThat(fields).singleElement()
        .satisfies(row -> assertThat(row)
            .containsEntry("FieldType", "Label")
            .containsEntry("Label", "Hello")
            .containsEntry("ID", "label-id"));
  }

  @CCD(
      label = "Name",
      hint = "Hint",
      regex = ".*",
      showSummaryContent = true,
      searchable = false,
      showCondition = "a=\"b\"",
      displayOrder = 3,
      categoryID = "cat",
      min = 1,
      max = 9,
      retainHiddenValue = true
  )
  @Label(id = "label-id", value = "Hello")
  private static class Annotated {
  }
}
