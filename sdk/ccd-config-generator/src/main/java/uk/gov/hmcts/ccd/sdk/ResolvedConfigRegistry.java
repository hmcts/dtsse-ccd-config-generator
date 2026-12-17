package uk.gov.hmcts.ccd.sdk;

import com.google.common.base.Supplier;
import com.google.common.base.Suppliers;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.Maps;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import uk.gov.hmcts.ccd.sdk.api.CaseDetails;
import uk.gov.hmcts.ccd.sdk.api.Event;
import uk.gov.hmcts.ccd.sdk.api.callback.AboutToStartOrSubmitResponse;
import uk.gov.hmcts.ccd.sdk.api.callback.PostEventHook;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListTab;

/**
 * Simple catalogue for resolved CCD configurations so other components can access
 * case-type metadata without reaching into controller internals.
 */
@Component
public class ResolvedConfigRegistry {

  private static final String DOCUMENT_UPDATED_EVENT_ID = "DocumentUpdated";

  private final Supplier<ImmutableMap<String, ResolvedCCDConfig<?, ?, ?>>> configsByCaseType;
  private final Map<String, Set<String>> taskListFieldIds = new ConcurrentHashMap<>();

  /**
   * Resolves the configs when first asked for them: they are built from every case type's config, and a
   * config may depend on a runtime service that holds this registry, such as one running system events.
   */
  @Autowired
  public ResolvedConfigRegistry(ObjectProvider<List<ResolvedCCDConfig<?, ?, ?>>> configs) {
    this.configsByCaseType = Suppliers.memoize(() -> index(configs.getObject()));
  }

  public ResolvedConfigRegistry(List<ResolvedCCDConfig<?, ?, ?>> configs) {
    ImmutableMap<String, ResolvedCCDConfig<?, ?, ?>> indexed = index(configs);
    this.configsByCaseType = () -> indexed;
  }

  private static ImmutableMap<String, ResolvedCCDConfig<?, ?, ?>> index(List<ResolvedCCDConfig<?, ?, ?>> configs) {
    return Maps.uniqueIndex(configs, ResolvedCCDConfig::getCaseType);
  }

  public Collection<ResolvedCCDConfig<?, ?, ?>> getAll() {
    return configsByCaseType.get().values();
  }

  public Optional<ResolvedCCDConfig<?, ?, ?>> find(String caseType) {
    return Optional.ofNullable(configsByCaseType.get().get(caseType));
  }

  public ResolvedCCDConfig<?, ?, ?> getRequired(String caseType) {
    return find(caseType).orElseThrow(() -> new IllegalArgumentException("No config for case type " + caseType));
  }

  public Map<String, ResolvedCCDConfig<?, ?, ?>> asMap() {
    return configsByCaseType.get();
  }

  /**
   * The case data without the fields a task list generates. They exist in the definition only for the case view to
   * fill in, so CCD sends them back with the case, but they are not the service's data and never reach it or its
   * store. Data of an unknown case type is returned as it is.
   */
  public <V> Map<String, V> withoutTaskListFields(String caseType, Map<String, V> data) {
    if (data == null || caseType == null) {
      return data;
    }
    Set<String> generated = taskListFieldIds(caseType);
    if (generated.isEmpty() || data.keySet().stream().noneMatch(generated::contains)) {
      return data;
    }
    Map<String, V> kept = new java.util.LinkedHashMap<>(data);
    kept.keySet().removeAll(generated);
    return kept;
  }

  /**
   * Whether the property is a field a task list generates for a case type whose case data is the given class.
   */
  public boolean isTaskListField(Class<?> caseClass, String property) {
    return getAll().stream().anyMatch(config -> config.getCaseClass().equals(caseClass)
        && taskListFieldIds(config.getCaseType()).contains(property));
  }

  private Set<String> taskListFieldIds(String caseType) {
    return taskListFieldIds.computeIfAbsent(caseType,
        id -> find(id).map(config -> TaskListTab.generatedFieldIds(config.getEvents().values())).orElse(Set.of()));
  }

  public Map<String, Object> applyPreEventHooks(String caseType, Map<String, Object> data) {
    ResolvedCCDConfig<?, ?, ?> config = getRequired(caseType);
    Function<Map<String, Object>, Map<String, Object>> pipeline =
        config.getPreEventHooks().stream().reduce(Function.identity(), Function::andThen);
    return pipeline.apply(data);
  }

  public boolean hasPostEventHooks(String caseType) {
    return !getRequired(caseType).getPostEventHooks().isEmpty();
  }

  /**
   * Passes an about-to-submit handler's response through the case type's post-event hooks in
   * registration order. A hook's exception propagates to the caller.
   *
   * <p>With no hooks registered the response is returned as it is, null included. Otherwise a null
   * response reaches the first hook as an empty one, which CCD treats as no change, and a hook that
   * returns null fails the submission.
   */
  @SuppressWarnings({"rawtypes", "unchecked"})
  public AboutToStartOrSubmitResponse applyPostEventHooks(String caseType, String eventId,
                                                          CaseDetails details, CaseDetails detailsBefore,
                                                          AboutToStartOrSubmitResponse response) {
    List<PostEventHook> hooks = (List) getRequired(caseType).getPostEventHooks();
    if (hooks.isEmpty()) {
      return response;
    }
    AboutToStartOrSubmitResponse result = response == null
        ? AboutToStartOrSubmitResponse.builder().build()
        : response;
    for (PostEventHook hook : hooks) {
      result = hook.handle(eventId, details, detailsBefore, result);
      if (result == null) {
        throw new IllegalStateException("A post-event hook of case type " + caseType
            + " returned no response for event " + eventId);
      }
    }
    return result;
  }

  public Event<?, ?, ?> getRequiredEvent(String caseType, String eventId) {
    var config = getRequired(caseType);
    var events = config.getEvents();
    var resolved = events.get(eventId);
    if (resolved != null) {
      return resolved;
    }

    if (DOCUMENT_UPDATED_EVENT_ID.equals(eventId)) {
      return synthesiseDocumentUpdatedEvent(config);
    }

    throw new IllegalArgumentException("No event " + eventId + " defined for case type " + caseType);
  }

  public Optional<String> labelForState(String caseType, String stateId) {
    ResolvedCCDConfig<?, ?, ?> config = configsByCaseType.get().get(caseType);
    if (config == null || stateId == null) {
      return Optional.empty();
    }
    return config.labelForState(stateId);
  }

  private Event<?, ?, ?> synthesiseDocumentUpdatedEvent(ResolvedCCDConfig<?, ?, ?> config) {
    // CCD orchestrates DocumentUpdated as a system event; mirror that here so services
    // do not need to declare it explicitly in decentralised runtimes.
    @SuppressWarnings({"rawtypes", "unchecked"})
    Event.EventBuilder builder = Event.EventBuilder.builder(
        DOCUMENT_UPDATED_EVENT_ID,
        config.getCaseClass(),
        new PropertyUtils(),
        (Set) config.getAllStates(),
        (Set) config.getAllStates()
    );
    builder.name("Document updated");
    Event event = builder.doBuild();
    event.setDescription("Synthetic system event handled automatically by the decentralised runtime.");
    return event;
  }
}
