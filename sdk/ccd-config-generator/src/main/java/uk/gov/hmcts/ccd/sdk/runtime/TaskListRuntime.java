package uk.gov.hmcts.ccd.sdk.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.ResolvableType;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.api.Event;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListDraftStore;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListHooks;

/**
 * Opens the task list of an event for a request. The service supplies a {@link TaskListDraftStore} bean, and may
 * supply a {@link TaskListHooks} bean per case data type.
 */
@Component
public class TaskListRuntime {

  private static final TaskListHooks<Object> NO_HOOKS = new TaskListHooks<>() { };

  private final ResolvedConfigRegistry registry;
  private final ObjectMapper mapper;
  private final ObjectProvider<TaskListDraftStore> stores;
  private final ObjectProvider<TaskListHooks<?>> hooks;

  public TaskListRuntime(ResolvedConfigRegistry registry, ObjectMapper mapper,
                         ObjectProvider<TaskListDraftStore> stores, ObjectProvider<TaskListHooks<?>> hooks) {
    this.registry = registry;
    this.mapper = mapper;
    this.stores = stores;
    this.hooks = hooks;
  }

  /**

   * The session for the event, empty when it has no task list or the service says not to use it for this case.

   */
  public Optional<TaskListSession> open(String caseType, String eventId, long caseReference) {
    return registry.find(caseType).flatMap(config -> open(config, config.getEvents().get(eventId), caseReference));
  }

  private Optional<TaskListSession> open(ResolvedCCDConfig<?, ?, ?> config, Event<?, ?, ?> event,
                                         long caseReference) {
    if (event == null || event.getTaskList() == null) {
      return Optional.empty();
    }
    TaskListHooks<?> eventHooks = hooksFor(config);
    if (!((TaskListHooks<Object>) eventHooks).usesTaskList(caseReference, event.getId())) {
      return Optional.empty();
    }
    TaskListDraftStore store = stores.getIfAvailable();
    if (store == null) {
      throw new IllegalStateException("Event '%s' has a task list, so the service must provide a TaskListDraftStore"
          .formatted(event.getId()));
    }
    return Optional.of(new TaskListSession(caseReference, event.getId(), event.getTaskList(), eventHooks, store,
        config.getCaseClass(), mapper));
  }

  /**
   * Adds the task list's fields to a case as it is viewed, for each task list event that can be started in the
   * case's state.
   */
  public void addViewFields(String caseType, long caseReference, String state, Map<String, JsonNode> projected) {
    Optional<ResolvedCCDConfig<?, ?, ?>> found = registry.find(caseType);
    if (found.isEmpty() || state == null) {
      return;
    }
    ResolvedCCDConfig<?, ?, ?> config = found.get();
    for (Event<?, ?, ?> event : config.getEvents().values()) {
      if (event.getTaskList() == null || event.getPreState().stream().noneMatch(s -> state.equals(s.toString()))) {
        continue;
      }
      open(config, event, caseReference).ifPresent(session -> {
        ObjectNode view = mapper.createObjectNode();
        projected.forEach(view::set);
        session.viewValues(view).forEach((field, value) -> projected.put(field, TextNode.valueOf(value)));
      });
    }
  }

  private TaskListHooks<?> hooksFor(ResolvedCCDConfig<?, ?, ?> config) {
    List<TaskListHooks<?>> candidates = hooks.orderedStream().toList();
    for (TaskListHooks<?> candidate : candidates) {
      ResolvableType type = ResolvableType.forClass(ClassUtils.getUserClass(candidate)).as(TaskListHooks.class);
      Class<?> dataClass = type.getGeneric(0).resolve();
      boolean forCaseType = candidate.caseTypeIds().isEmpty()
          ? config.getCaseClass().equals(dataClass)
          : candidate.caseTypeIds().contains(config.getCaseType());
      if (forCaseType) {
        return candidate;
      }
    }
    return NO_HOOKS;
  }
}
