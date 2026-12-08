package uk.gov.hmcts.ccd.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.annotation.JsonGetter;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.lang.invoke.MethodHandleInfo;
import java.lang.invoke.SerializedLambda;
import java.lang.reflect.Constructor;
import java.util.List;
import java.util.Optional;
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
    assertThat(propertyUtils.getPropertyType(Sample.class, Sample::getAField))
        .isEqualTo(String.class);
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
  public void returnsEmptyJsonPropertyName() {
    assertThat(propertyUtils.getPropertyName(Sample.class, Sample::getEmptyNamed)).isEmpty();
  }

  @Test
  public void returnsDerivedNameWhenNoMatchingFieldExists() {
    assertThat(propertyUtils.getPropertyName(Sample.class, Sample::plainValue)).isEqualTo("plainValue");
  }

  @Test
  public void throwsWhenPropertyCannotBeResolved() {
    TypedPropertyGetter<Sample, String> broken = sample -> sample.getPlain();
    assertThatThrownBy(() -> propertyUtils.getPropertyType(Sample.class, broken))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  public void throwsWhenGetterIsNotSerializableLambda() {
    TypedPropertyGetter<Sample, String> anonymous = new TypedPropertyGetter<>() {
      @Override
      public String get(Sample sample) {
        return sample.getPlain();
      }
    };
    assertThatThrownBy(() -> propertyUtils.getPropertyName(Sample.class, anonymous))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Unable to introspect property getter lambda");
  }

  @Test
  public void throwsWhenLambdaReplacementIsInvalid() {
    assertThatThrownBy(() -> propertyUtils.getPropertyName(Sample.class, new InvalidReplacementGetter()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Invalid lambda replacement");
  }

  @Test
  public void throwsWhenLambdaImplementationClassCannotBeLoaded() throws Exception {
    TypedPropertyGetter<Sample, String> getter = missingClassGetter();
    assertThatThrownBy(() -> propertyUtils.getPropertyName(Sample.class, getter))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Unable to resolve class for property getter");
  }

  @Test
  @SuppressWarnings("unchecked")
  public void throwsWhenListValuePropertyIsNotParameterizedList() {
    TypedPropertyGetter<Sample, List<ListValue<String>>> getter =
        (TypedPropertyGetter) (TypedPropertyGetter<Sample, String>) Sample::getPlain;
    assertThatThrownBy(() -> propertyUtils.getListValueElementType(Sample.class, getter))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Property is not parameterized as a List");
  }

  @Test
  @SuppressWarnings("unchecked")
  public void throwsWhenListElementsAreNotListValue() {
    TypedPropertyGetter<Sample, List<ListValue<String>>> getter =
        (TypedPropertyGetter) (TypedPropertyGetter<Sample, List<String>>) Sample::getPlainList;
    assertThatThrownBy(() -> propertyUtils.getListValueElementType(Sample.class, getter))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Property is not parameterized as ListValue");
  }

  @Test
  @SuppressWarnings("unchecked")
  public void throwsWhenListElementsAreParameterizedButNotListValue() {
    TypedPropertyGetter<Sample, List<ListValue<String>>> getter =
        (TypedPropertyGetter) (TypedPropertyGetter<Sample, List<Optional<String>>>) Sample::getOptionals;
    assertThatThrownBy(() -> propertyUtils.getListValueElementType(Sample.class, getter))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Property is not a ListValue collection");
  }

  @Test
  @SuppressWarnings("unchecked")
  public void throwsWhenListValueElementTypeCannotBeDetermined() {
    TypedPropertyGetter<Sample, List<ListValue<String>>> getter =
        (TypedPropertyGetter) (TypedPropertyGetter<Sample, List<ListValue<?>>>) Sample::getWildcardItems;
    assertThatThrownBy(() -> propertyUtils.getListValueElementType(Sample.class, getter))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Unable to determine ListValue element type");
  }

  @Test
  public void throwsWhenSetterIsNotAReadableProperty() throws Exception {
    TypedPropertyGetter<Sample, String> setterGetter = methodGetter(
        Sample.class.getName().replace('.', '/'),
        "setWriteOnly",
        "(Ljava/lang/String;)V",
        "(Luk/gov/hmcts/ccd/sdk/PropertyUtilsTest$Sample;)Ljava/lang/String;");
    assertThatThrownBy(() -> propertyUtils.getPropertyType(Sample.class, setterGetter))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Unable to resolve getter method");
  }

  @Test
  public void findFieldAndDerivePropertyNameNullEdgesViaReflection() throws Exception {
    var findField = PropertyUtils.class.getDeclaredMethod("findField", Class.class, String.class);
    findField.setAccessible(true);
    assertThat(findField.invoke(propertyUtils, Sample.class, null)).isNull();
    assertThat(findField.invoke(propertyUtils, Sample.class, "")).isNull();

    var derive = PropertyUtils.class.getDeclaredMethod("derivePropertyName", java.lang.reflect.Method.class);
    derive.setAccessible(true);
    assertThat(derive.invoke(propertyUtils, new Object[]{null})).isNull();

    var decapitalize = PropertyUtils.class.getDeclaredMethod("decapitalize", String.class);
    decapitalize.setAccessible(true);
    assertThat(decapitalize.invoke(propertyUtils, new Object[]{null})).isNull();
  }

  @Test
  public void resolvePropertyDescriptorFallsBackToReadMethodScan() {
    assertThat(propertyUtils.getPropertyName(UrlBean.class, UrlBean::getURL)).isEqualTo("URL");
    assertThat(propertyUtils.getPropertyType(UrlBean.class, UrlBean::getURL)).isEqualTo(String.class);

    assertThat(propertyUtils.getPropertyName(OddBean.class, OddBean::weirdRead)).isEqualTo("weirdRead");
    assertThatThrownBy(() -> propertyUtils.getPropertyType(OddBean.class, OddBean::weirdRead))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Unable to resolve property descriptor");
  }

  @Test
  public void resolvePropertyNameFallsBackWhenDescriptorMissing() throws Exception {
    var resolvePropertyName = PropertyUtils.class.getDeclaredMethod(
        "resolvePropertyName", Class.class, TypedPropertyGetter.class, java.beans.PropertyDescriptor.class);
    resolvePropertyName.setAccessible(true);

    assertThat(resolvePropertyName.invoke(propertyUtils, OddBean.class,
        (TypedPropertyGetter<OddBean, String>) OddBean::weirdRead, null))
        .isEqualTo("weirdRead");
  }

  @Test
  public void derivePropertyNameKeepsBareGetMethodName() throws Exception {
    var derive = PropertyUtils.class.getDeclaredMethod("derivePropertyName", java.lang.reflect.Method.class);
    derive.setAccessible(true);
    assertThat(derive.invoke(propertyUtils, SampleWithGet.class.getMethod("get"))).isEqualTo("get");
  }

  @Test
  public void resolvePropertyDescriptorMatchesReadMethodWhenPrimaryLookupMisses() throws Exception {
    var resolvePropertyDescriptor = PropertyUtils.class.getDeclaredMethod(
        "resolvePropertyDescriptor", Class.class, TypedPropertyGetter.class);
    resolvePropertyDescriptor.setAccessible(true);

    Object descriptor = resolvePropertyDescriptor.invoke(
        propertyUtils, MismatchedNameBean.class,
        (TypedPropertyGetter<MismatchedNameBean, String>) MismatchedNameBean::getuRL);
    assertThat(descriptor).isNotNull();
    assertThat(((java.beans.PropertyDescriptor) descriptor).getReadMethod().getName())
        .isEqualTo("getuRL");
  }

  private static TypedPropertyGetter<Sample, String> missingClassGetter() throws Exception {
    return methodGetter(
        "does/not/Exist",
        "getPlain",
        "()Ljava/lang/String;",
        "(Luk/gov/hmcts/ccd/sdk/PropertyUtilsTest$Sample;)Ljava/lang/String;");
  }

  private static TypedPropertyGetter<Sample, String> methodGetter(
      String implClass, String methodName, String implMethodSignature, String instantiatedMethodType)
      throws Exception {
    Constructor<SerializedLambda> constructor = SerializedLambda.class.getDeclaredConstructor(
        Class.class, String.class, String.class, String.class, int.class, String.class, String.class,
        String.class, String.class, Object[].class);
    constructor.setAccessible(true);
    SerializedLambda lambda = constructor.newInstance(
        PropertyUtilsTest.class,
        TypedPropertyGetter.class.getName().replace('.', '/'),
        "apply",
        "(Ljava/lang/Object;)Ljava/lang/Object;",
        MethodHandleInfo.REF_invokeVirtual,
        implClass,
        methodName,
        implMethodSignature,
        instantiatedMethodType,
        new Object[0]);
    return new SerializedLambdaGetter(lambda);
  }

  private static final class InvalidReplacementGetter implements TypedPropertyGetter<Sample, String> {
    @Override
    public String get(Sample sample) {
      return sample.getPlain();
    }

    private Object writeReplace() {
      return "not-a-serialized-lambda";
    }
  }

  private static final class SerializedLambdaGetter implements TypedPropertyGetter<Sample, String> {
    private final SerializedLambda lambda;

    private SerializedLambdaGetter(SerializedLambda lambda) {
      this.lambda = lambda;
    }

    @Override
    public String get(Sample sample) {
      return sample.getPlain();
    }

    private Object writeReplace() {
      return lambda;
    }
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

    @JsonProperty("")
    private String emptyNamed;

    private List<ListValue<String>> items;

    private List<ListValue<List<String>>> nestedItems;

    private List<String> plainList;

    private List<Optional<String>> optionals;

    private List<ListValue<?>> wildcardItems;

    private boolean ready;

    private boolean flag;

    private String writeOnly;

    @JsonGetter("alias")
    public String getAliased() {
      return aliased;
    }

    public boolean hasFlag() {
      return flag;
    }

    public String plainValue() {
      return plain;
    }

    public void setWriteOnly(String writeOnly) {
      this.writeOnly = writeOnly;
    }
  }

  /** Read method whose bean name does not match BeanUtils' primary lookup. */
  public static class OddBean {
    private String value;

    public String weirdRead() {
      return value;
    }
  }

  /** getURL decapitalizes to URL, while the bean property is often exposed as url. */
  public static class UrlBean {
    private String url;

    public String getURL() {
      return url;
    }

    public void setURL(String url) {
      this.url = url;
    }
  }

  /**
   * getuRL derives to "uRL", while JavaBeans Introspector typically exposes the property under a
   * different name, forcing the read-method scan fallback in resolvePropertyDescriptor.
   */
  public static class MismatchedNameBean {
    private String value;

    public String getuRL() {
      return value;
    }

    public void setuRL(String value) {
      this.value = value;
    }
  }

  public static class SampleWithGet {
    public String get() {
      return "x";
    }
  }
}
