package uk.gov.hmcts.ccd.sdk.generator;

import com.google.common.collect.Lists;
import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.api.Event;
import uk.gov.hmcts.ccd.sdk.api.HasRole;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListTab;

/**
 * Declares the case fields a task list reads: each section's status and entry page, and whether the task list is
 * shown. They are not part of the service's case data; the runtime fills them in when the case is viewed.
 */
@Component
class TaskListFieldGenerator<T, S, R extends HasRole> implements ConfigGenerator<T, S, R> {

  @Override
  public void write(File outputFolder, ResolvedCCDConfig<T, S, R> config) {
    List<Map<String, Object>> fields = Lists.newArrayList();
    for (Event<T, R, S> event : config.getEvents().values()) {
      if (event.getTaskList() == null) {
        continue;
      }
      TaskListTab.fieldTypes(event.getTaskList()).forEach((id, type) -> {
        Map<String, Object> field = CaseFieldGenerator.getField(config.getCaseType(), id);
        field.put("FieldType", type);
        field.put("Searchable", "N");
        JsonUtils.ensureDefaultLabel(field);
        fields.add(field);
      });
    }
    if (fields.isEmpty()) {
      return;
    }
    Path path = Paths.get(outputFolder.getPath(), "CaseField.json");
    JsonUtils.mergeInto(path, fields, new JsonUtils.AddMissing(), "ID");
  }
}
