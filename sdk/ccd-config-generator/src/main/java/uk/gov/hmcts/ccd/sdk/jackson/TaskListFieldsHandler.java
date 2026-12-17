package uk.gov.hmcts.ccd.sdk.jackson;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.deser.DeserializationProblemHandler;
import java.io.IOException;
import java.util.function.Supplier;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;

/**
 * Skips the case fields a task list generates when case data is read into the service's case type. They are in the
 * definition, so CCD returns them with the case, but the case type has no property for them.
 */
public class TaskListFieldsHandler extends DeserializationProblemHandler {

  private final Supplier<ResolvedConfigRegistry> registry;

  /**
   * Reads the registry on first use, as it is built from configs that may need the mapper.
   *
   * @param registry the registry of the service's case types
   */
  public TaskListFieldsHandler(Supplier<ResolvedConfigRegistry> registry) {
    this.registry = registry;
  }

  @Override
  public boolean handleUnknownProperty(DeserializationContext context, JsonParser parser,
                                       JsonDeserializer<?> deserializer, Object beanOrClass, String propertyName)
      throws IOException {
    ResolvedConfigRegistry resolved = registry.get();
    Class<?> type = beanOrClass instanceof Class<?> clazz ? clazz : beanOrClass.getClass();
    if (resolved != null && resolved.isTaskListField(type, propertyName)) {
      parser.skipChildren();
      return true;
    }
    return false;
  }
}
