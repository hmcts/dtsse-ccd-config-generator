package uk.gov.hmcts.ccd.sdk.runtime;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.ResolvableType;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.api.Event;
import uk.gov.hmcts.ccd.sdk.api.Tab;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListDraftStore;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListHooks;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListSummaryRenderer;

/**
 * Opens the task list of an event for a request. The service supplies a {@link TaskListDraftStore} bean, and may
 * supply a {@link TaskListHooks} bean per case data type.
 */
@Slf4j
@Component
public class TaskListRuntime {

  private static final TaskListHooks<Object> NO_HOOKS = new TaskListHooks<>() { };

  private final ResolvedConfigRegistry registry;
  private final ObjectMapper mapper;
  private final ObjectProvider<TaskListDraftStore> stores;
  private final ObjectProvider<TaskListHooks<?>> hooks;
  private final Map<String, CaseTypeJson> caseTypeJson = new ConcurrentHashMap<>();
  private final Map<String, TaskListHooks<?>> hooksByCaseType = new ConcurrentHashMap<>();
  private final TaskListSummaryRenderer summaryRenderer;

  public TaskListRuntime(ResolvedConfigRegistry registry, ObjectMapper mapper,
                         ObjectProvider<TaskListDraftStore> stores, ObjectProvider<TaskListHooks<?>> hooks) {
    this.registry = registry;
    this.mapper = mapper;
    this.stores = stores;
    this.hooks = hooks;
    this.summaryRenderer = new TaskListSummaryRenderer(mapper);
  }

  /**
   * The session for the event, empty when it has no task list or the service says not to use it for this case.
   *
   * @param state the case's state, or null when the event is creating it
   */
  public Optional<TaskListSession> open(String caseType, String eventId, long caseReference, String state) {
    return registry.find(caseType)
        .flatMap(config -> open(config, config.getEvents().get(eventId), caseReference, state));
  }

  private Optional<TaskListSession> open(ResolvedCCDConfig<?, ?, ?> config, Event<?, ?, ?> event,
                                         long caseReference, String state) {
    if (!usesTaskList(config, event, caseReference)) {
      return Optional.empty();
    }
    TaskListHooks<?> eventHooks = hooksFor(config);
    TaskListDraftStore store = stores.getIfAvailable();
    if (store == null) {
      throw new IllegalStateException("Event '%s' has a task list, so the service must provide a TaskListDraftStore"
          .formatted(event.getId()));
    }
    CaseTypeJson json = caseTypeJson.computeIfAbsent(config.getCaseType(), type -> caseTypeJson(config));
    return Optional.of(new TaskListSession(caseReference, event.getId(), event.getTaskList(), eventHooks, store,
        config.getCaseClass(), mapper, json.snapshotMapper(), json.nullsMapper(), json.defaults(),
        metadata(config, caseReference, state), summaryRenderer, taskListPath(config, event, caseReference)));
  }

  /**
   * The case's page in Manage Case, open at the tab the task list is drawn on, relative to the page of the event
   * the link is on ({@code /cases/case-details/[jurisdiction/case type/]case/trigger/event/page}).
   *
   * <p>Manage Case follows a link that starts with {@code /} inside the app, and shows the case as it loaded it when
   * the event started, so the task list would show the statuses from before the event's pages were saved. It loads
   * a relative link as a new page, which reads the case again.
   */
  private static String taskListPath(ResolvedCCDConfig<?, ?, ?> config, Event<?, ?, ?> event, long caseReference) {
    String tabId = event.getTaskList().getTabId();
    String tabLabel = Optional.ofNullable(config.getTabs()).orElse(List.of()).stream()
        .filter(tab -> tabId.equals(tab.getTabID()) && tab.getLabelText() != null)
        .map(Tab::getLabelText).findFirst().orElse(event.getTaskList().getTabLabel());
    return "../../../" + caseReference + "#" + URLEncoder.encode(tabLabel, StandardCharsets.UTF_8).replace("+", "%20");
  }

  /**
   * Whether the service uses the task list of the event for the current user, which is also whether the user may
   * start it again.
   */
  public boolean usesTaskList(String caseType, String taskListEventId, long caseReference) {
    return registry.find(caseType)
        .map(config -> usesTaskList(config, config.getEvents().get(taskListEventId), caseReference)).orElse(false);
  }

  private boolean usesTaskList(ResolvedCCDConfig<?, ?, ?> config, Event<?, ?, ?> event, long caseReference) {
    return event != null && event.getTaskList() != null
        && ((TaskListHooks<Object>) hooksFor(config)).usesTaskList(caseReference, event.getId());
  }

  /**
   * Empties the draft of the task list event, as the start again event does when the user confirms.
   */
  public void resetDraft(long caseReference, String taskListEventId) {
    TaskListDraftStore store = stores.getIfAvailable();
    if (store == null) {
      throw new IllegalStateException("Event '%s' has a task list, so the service must provide a TaskListDraftStore"
          .formatted(taskListEventId));
    }
    store.reset(caseReference, taskListEventId);
  }

  /**
   * What every session of a case type shares: the mapper that leaves out nulls, and what a case with no answers
   * holds, which is what the typed case fills in for whatever it is not sent.
   */
  private CaseTypeJson caseTypeJson(ResolvedCCDConfig<?, ?, ?> config) {
    ObjectMapper snapshotMapper = mapper.copy().setSerializationInclusion(JsonInclude.Include.NON_NULL);
    try {
      Object empty = mapper.treeToValue(mapper.createObjectNode(), config.getCaseClass());
      return new CaseTypeJson(snapshotMapper, mapper.copy().setSerializationInclusion(JsonInclude.Include.ALWAYS),
          snapshotMapper.valueToTree(empty));
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("Failed to read an empty " + config.getCaseClass().getName(), e);
    }
  }

  private record CaseTypeJson(ObjectMapper snapshotMapper, ObjectMapper nullsMapper, JsonNode defaults) {
  }

  /**
   * The case metadata that show conditions can refer to, as Manage Case holds it. The dates, security
   * classification and access flags are not known here, so conditions on them are treated as true.
   */
  private static Map<String, String> metadata(ResolvedCCDConfig<?, ?, ?> config, long caseReference, String state) {
    Map<String, String> metadata = new HashMap<>();
    metadata.put("[CASE_REFERENCE]", String.valueOf(caseReference));
    metadata.put("[CASE_TYPE]", config.getCaseType());
    metadata.put("[JURISDICTION]", config.getJurId());
    if (state != null) {
      metadata.put("[STATE]", state);
    }
    metadata.values().removeIf(Objects::isNull);
    return metadata;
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
      try {
        open(config, event, caseReference, state).ifPresent(session -> {
          ObjectNode view = mapper.createObjectNode();
          projected.forEach(view::set);
          projected.putAll(session.viewFields(view));
        });
      } catch (RuntimeException e) {
        log.warn("The task list of event {} on case {} cannot be shown ({}), so its fields are left out of the case"
            + " view", event.getId(), caseReference, e.getMessage(), e);
      }
    }
  }

  private TaskListHooks<?> hooksFor(ResolvedCCDConfig<?, ?, ?> config) {
    return hooksByCaseType.computeIfAbsent(config.getCaseType(), caseType -> resolveHooks(config));
  }

  private TaskListHooks<?> resolveHooks(ResolvedCCDConfig<?, ?, ?> config) {
    List<TaskListHooks<?>> matching = new ArrayList<>();
    for (TaskListHooks<?> candidate : hooks.orderedStream().toList()) {
      Class<?> beanClass = ClassUtils.getUserClass(candidate);
      Class<?> dataClass = ResolvableType.forClass(beanClass).as(TaskListHooks.class).getGeneric(0).resolve();
      if (dataClass == null && candidate.caseTypeIds().isEmpty()) {
        throw new IllegalStateException(("The TaskListHooks bean %s does not say which case data type it is for:"
            + " declare it as a class implementing TaskListHooks<YourCaseData>, not a lambda or raw type, or"
            + " override caseTypeIds()").formatted(beanClass.getName()));
      }
      boolean forCaseType = candidate.caseTypeIds().isEmpty()
          ? config.getCaseClass().equals(dataClass)
          : candidate.caseTypeIds().contains(config.getCaseType());
      if (forCaseType) {
        matching.add(candidate);
      }
    }
    if (matching.size() > 1) {
      throw new IllegalStateException("More than one TaskListHooks bean is for case type %s: %s".formatted(
          config.getCaseType(), matching.stream().map(hook -> ClassUtils.getUserClass(hook).getName()).toList()));
    }
    return matching.isEmpty() ? NO_HOOKS : matching.getFirst();
  }
}
