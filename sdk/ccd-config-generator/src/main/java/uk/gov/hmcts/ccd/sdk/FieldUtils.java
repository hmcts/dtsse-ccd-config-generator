package uk.gov.hmcts.ccd.sdk;

import static org.springframework.util.StringUtils.capitalize;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.stream.Collectors;
import org.springframework.util.ReflectionUtils;
import uk.gov.hmcts.ccd.sdk.api.CCD;

public class FieldUtils {

  public static boolean isFieldIgnored(Field field) {
    CCD cf = field.getAnnotation(CCD.class);

    return null != field.getAnnotation(JsonIgnore.class) || (null != cf && cf.ignore());
  }

  public static List<Field> getCaseFields(Class caseDataClass) {
    List<Field> fields = new ArrayList<>();
    ReflectionUtils.doWithFields(caseDataClass, fields::add, field -> true);
    return fields.stream()
        .filter(f -> !isFieldIgnored(f))
        .collect(Collectors.toList());
  }

  public static String getFieldId(Field field) {
    return getFieldId(field, null);
  }

  public static String getFieldId(Field field, String prefix) {
    JsonProperty j = field.getAnnotation(JsonProperty.class);
    String name = j != null ? j.value() : field.getName();

    return null == prefix || prefix.isEmpty() ? name : prefix.concat(capitalize(name));
  }

  /**
   * Receives each case field that is not {@code @JsonUnwrapped}, with the id prefix of its unwrapped parents.
   */
  @FunctionalInterface
  public interface CaseFieldVisitor<C> {
    void visit(Field field, String prefix, C context);
  }

  /**
   * Walks the case fields of a class, descending into {@code @JsonUnwrapped} ones with the id prefix they add.
   *
   * @param context a value derived for each field from its parent's, such as inherited access, passed to the visitor
   *     and down to an unwrapped field's children
   * @param derive gives the context for a field from the context of its parent
   */
  public static <C> void walkCaseFields(Class<?> parent, String prefix, C context,
                                        BiFunction<C, Field, C> derive, CaseFieldVisitor<C> visitor) {
    for (Field field : getCaseFields(parent)) {
      C fieldContext = derive.apply(context, field);
      JsonUnwrapped unwrapped = field.getAnnotation(JsonUnwrapped.class);
      if (unwrapped == null) {
        visitor.visit(field, prefix, fieldContext);
      } else {
        String childPrefix = prefix == null || prefix.isEmpty() ? unwrapped.prefix()
            : prefix.concat(capitalize(unwrapped.prefix()));
        walkCaseFields(field.getType(), childPrefix, fieldContext, derive, visitor);
      }
    }
  }

  public static Optional<JsonUnwrapped> isUnwrappedField(Class caseDataClass, String fieldName) {
    Field field = ReflectionUtils.findField(caseDataClass, fieldName);
    if (field == null) {
      return Optional.empty();
    }
    ReflectionUtils.makeAccessible(field);
    return Optional.ofNullable(field.getAnnotation(JsonUnwrapped.class));
  }
}
