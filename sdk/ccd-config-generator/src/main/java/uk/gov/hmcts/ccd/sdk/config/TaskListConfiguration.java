package uk.gov.hmcts.ccd.sdk.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.runtime.TaskListRuntime;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListDraftStore;

/**
 * Stops a service that declares a task list event from starting without what the event needs at runtime.
 */
@AutoConfiguration
public class TaskListConfiguration {

  @Bean
  public static SmartInitializingSingleton ccdTaskListRuntimeCheck(
      ObjectProvider<ResolvedConfigRegistry> registry, ObjectProvider<TaskListRuntime> runtime,
      ObjectProvider<TaskListDraftStore> stores) {
    return () -> registry.ifAvailable(resolved -> {
      boolean declared = resolved.getAll().stream()
          .anyMatch(config -> config.getEvents().values().stream().anyMatch(event -> event.getTaskList() != null));
      if (declared && stores.getIfAvailable() == null) {
        throw new IllegalStateException("The service declares task list events, so it must provide a"
            + " TaskListDraftStore bean");
      }
      if (declared && runtime.getIfAvailable() == null) {
        throw new IllegalStateException("The service declares task list events, but the TaskListRuntime bean is not"
            + " available; component-scan uk.gov.hmcts.ccd.sdk.runtime");
      }
    });
  }
}
