package uk.gov.hmcts.ccd.sdk.jackson;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import java.util.Map;
import java.util.Set;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;

/**
 * Lets a mapper read case data that CCD returns with the case fields a task list generates. They are in the
 * definition, so CCD sends them back, but the case type has no property for them. They are declared as ignored
 * properties of the case class, and of its builder when it is read through one, so reading looks nothing up.
 */
public final class TaskListFieldsIgnorer {

  private TaskListFieldsIgnorer() {
  }

  public static void register(ObjectMapper mapper, ResolvedConfigRegistry registry) {
    for (Map.Entry<Class<?>, Set<String>> entry : registry.taskListFieldIdsByCaseClass().entrySet()) {
      JsonIgnoreProperties.Value ignored = JsonIgnoreProperties.Value.forIgnoredProperties(entry.getValue());
      Class<?> caseClass = entry.getKey();
      var override = mapper.configOverride(caseClass);
      override.setIgnorals(merged(override.getIgnorals(), ignored));
      JsonDeserialize deserialize = caseClass.getAnnotation(JsonDeserialize.class);
      if (deserialize != null && deserialize.builder() != Void.class) {
        var builderOverride = mapper.configOverride(deserialize.builder());
        builderOverride.setIgnorals(merged(builderOverride.getIgnorals(), ignored));
      }
    }
  }

  private static JsonIgnoreProperties.Value merged(JsonIgnoreProperties.Value existing,
                                                   JsonIgnoreProperties.Value generated) {
    return JsonIgnoreProperties.Value.merge(existing, generated);
  }
}
