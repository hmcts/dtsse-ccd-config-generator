package uk.gov.hmcts.ccd.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.annotation.JsonGetter;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import lombok.Getter;
import org.junit.Test;
import uk.gov.hmcts.ccd.sdk.api.TypedPropertyGetter;
import uk.gov.hmcts.ccd.sdk.type.ListValue;

public class PropertyUtilsTest {

  private final PropertyUtils propertyUtils = new PropertyUtils();

  @Test
  public void resolvesJsonPropertyAndJsonGetterNames() {
    assertThat(propertyUtils.getPropertyName(Sample.class, Sample::getNamed))
        .isEqualTo("json_named");
    assertThat(propertyUtils.getPropertyName(Sample.class, Sample::getAliased))
        .isEqualTo("alias");
    assertThat(propertyUtils.getPropertyName(Sample.class, Sample::getPlain))
        .isEqualTo("plain");
  }

  @Test
  public void resolvesUpperCamelGetterToDeclaredField() {
    assertThat(propertyUtils.getPropertyName(Sample.class, Sample::getAField))
        .isEqualTo("aField");
  }

  @Test
  public void resolvesPropertyTypeAndFieldAnnotation() {
    assertThat(propertyUtils.getPropertyType(Sample.class, Sample::getPlain))
        .isEqualTo(String.class);
    assertThat(propertyUtils.getAnnotationOfProperty(Sample.class, Sample::getNamed, JsonProperty.class))
        .isNotNull();
    assertThat(propertyUtils.getAnnotationOfProperty(Sample.class, Sample::getFieldOnly, JsonProperty.class))
        .isNotNull();
  }

  @Test
  public void resolvesListValueElementTypes() {
    assertThat(propertyUtils.getListValueElementType(Sample.class, Sample::getItems))
        .isEqualTo(String.class);
    assertThat(propertyUtils.getListValueElementType(Sample.class, Sample::getNestedItems))
        .isEqualTo(List.class);
  }

  @Test
  public void resolvesBooleanIsGetterNames() {
    assertThat(propertyUtils.getPropertyName(Sample.class, Sample::isReady)).isEqualTo("ready");
  }

  @Test
  public void resolvesHasPrefixGetters() {
    assertThat(propertyUtils.getPropertyName(Sample.class, Sample::hasFlag)).isEqualTo("flag");
    assertThat(propertyUtils.getPropertyType(Sample.class, Sample::hasFlag)).isEqualTo(boolean.class);
  }

  @Test
  public void returnsNullAnnotationWhenNeitherMethodNorFieldHasIt() {
    assertThat(propertyUtils.getAnnotationOfProperty(Sample.class, Sample::getPlain, JsonGetter.class))
        .isNull();
  }

  @Test
  public void throwsWhenPropertyCannotBeResolved() {
    TypedPropertyGetter<Sample, String> broken = sample -> sample.getPlain();
    assertThatThrownBy(() -> propertyUtils.getPropertyType(Sample.class, broken))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Getter
  public static class Sample {
    @JsonProperty("json_named")
    private String named;

    private String aliased;

    private String plain;

    private String aField;

    @JsonProperty("field_only")
    private String fieldOnly;

    private List<ListValue<String>> items;

    private List<ListValue<List<String>>> nestedItems;

    private boolean ready;

    private boolean flag;

    @JsonGetter("alias")
    public String getAliased() {
      return aliased;
    }

    public boolean hasFlag() {
      return flag;
    }
  }
}
