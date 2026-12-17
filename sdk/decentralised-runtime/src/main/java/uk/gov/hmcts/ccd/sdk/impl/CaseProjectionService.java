package uk.gov.hmcts.ccd.sdk.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ResolvableType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.ClassUtils;
import org.springframework.util.function.SingletonSupplier;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedCaseDetails;
import uk.gov.hmcts.ccd.domain.service.common.DefaultObjectMapperService;
import uk.gov.hmcts.ccd.domain.service.processor.GlobalSearchProcessorService;
import uk.gov.hmcts.ccd.sdk.CaseView;
import uk.gov.hmcts.ccd.sdk.CaseViewRequest;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.config.CcdCaseDataMapperConfiguration;
import uk.gov.hmcts.ccd.sdk.runtime.TaskListRuntime;

/**
 * Central place for loading {@link DecentralisedCaseDetails} with the
 * application-provided projection applied. Today this delegates to
 * {@link CaseDataRepository} for persistence, but the orchestration lives here so
 * callers stay agnostic of how the raw data is sourced.
 */
@Slf4j
@Service
class CaseProjectionService {

  private static final TypeReference<Map<String, JsonNode>> JSON_NODE_MAP = new TypeReference<>() {};
  private static final String SEARCH_CRITERIA = "SearchCriteria";

  private final CaseDataRepository caseDataRepository;
  private final ObjectMapper mapper;
  // Built on first use: the registry's configs come from every case type, and a case type's config may
  // depend on a service that runs system events, which project cases through this service.
  private final SingletonSupplier<Map<String, CaseViewBinding>> bindings;
  private final DefinitionRegistry definitionRegistry;
  private final GlobalSearchProcessorService globalSearchProcessorService;
  private final ObjectProvider<TaskListRuntime> taskLists;

  CaseProjectionService(CaseDataRepository caseDataRepository,
                        @Qualifier(CcdCaseDataMapperConfiguration.CCD_CASE_DATA_OBJECT_MAPPER)
                        ObjectMapper mapper,
                        List<CaseView<?, ?>> caseViews,
                        ResolvedConfigRegistry configRegistry,
                        DefinitionRegistry definitionRegistry,
                        ObjectProvider<TaskListRuntime> taskLists) {
    this.caseDataRepository = caseDataRepository;
    this.mapper = mapper;
    this.definitionRegistry = definitionRegistry;
    this.taskLists = taskLists;
    this.globalSearchProcessorService = new GlobalSearchProcessorService(new DefaultObjectMapperService(mapper));
    this.bindings = SingletonSupplier.of(() -> buildBindings(caseViews, configRegistry.asMap()));
  }

  /**
   * Loads and projects in one transaction, so the case view's reads share the connection that the SDK's own reads,
   * such as case event history, use. Without one, a view that holds a connection, as JPA does under open-in-view,
   * borrows a second for each SDK read, and concurrent loads can exhaust the pool.
   * Standalone reads are read-only. Event submissions join the existing writable transaction.
   *
   * <p>Loads one case for a write path, such as the audit snapshot of a submitted event: the case view's fields
   * only, never the task list fields, which exist for a user viewing the case.
   */
  @Transactional(readOnly = true)
  DecentralisedCaseDetails load(long caseRef) {
    DecentralisedCaseDetails raw = caseDataRepository.getCase(caseRef);
    return applyProjection(raw);
  }

  /**
   * Loads cases as CCD reads them, without the task list fields, which {@link #withTaskListFields} adds.
   */
  @Transactional(readOnly = true)
  List<DecentralisedCaseDetails> load(List<Long> caseRefs) {
    return caseDataRepository.getCases(caseRefs).stream()
        .map(this::applyProjection)
        .collect(Collectors.toList());
  }

  /**
   * Projects the case through its case view.
   */
  private DecentralisedCaseDetails applyProjection(DecentralisedCaseDetails raw) {
    var caseDetails = raw.getCaseDetails();
    long reference = caseDetails.getReference();
    String caseTypeId = caseDetails.getCaseTypeId();
    String state = caseDetails.getState();

    CaseViewBinding binding = bindings.obtain().get(caseTypeId);
    if (binding == null) {
      throw new IllegalStateException(
          "No CaseView registered for decentralised case type %s".formatted(caseTypeId));
    }

    Object blobCase = mapper.convertValue(caseDetails.getData(), binding.caseDataType());
    Enum<?> typedState = Enum.valueOf((Class<? extends Enum>) binding.stateType(), state);

    @SuppressWarnings("rawtypes")
    CaseViewRequest request = new CaseViewRequest(reference, typedState);
    @SuppressWarnings({"rawtypes", "unchecked"})
    Object projected = ((CaseView) binding.caseView()).getCase(request, blobCase);
    Map<String, JsonNode> projectedData = mapper.convertValue(projected, JSON_NODE_MAP);
    Map<String, JsonNode> viewed = projectedData;
    Map<String, JsonNode> serialised = definitionRegistry.find(caseTypeId)
        .filter(definition -> definition.getCaseField(SEARCH_CRITERIA).isPresent())
        .map(caseTypeDefinition -> stabiliseSearchCriteriaIds(
            globalSearchProcessorService.populateGlobalSearchData(caseTypeDefinition, viewed)))
        .orElse(viewed);

    caseDetails.setData(serialised);
    return raw;
  }

  /**
   * Adds the task list fields to the case of a request for a single case, which is a case view; a request for
   * several is a search or a list, which does not show them. The draft store is the service's and its reads cost a
   * query for each task list, so this is not part of {@link #load(List)}'s transaction: a store that fails, or marks
   * its own transaction rollback-only, then cannot leave the projection's transaction unable to commit, and no
   * second connection is borrowed while that transaction holds one. A failure leaves the case without the fields.
   */
  List<DecentralisedCaseDetails> withTaskListFields(List<DecentralisedCaseDetails> cases) {
    TaskListRuntime runtime = taskLists.getIfAvailable();
    if (runtime == null || cases.size() != 1) {
      return cases;
    }
    var details = cases.get(0).getCaseDetails();
    Map<String, JsonNode> withFields = new HashMap<>(details.getData());
    try {
      runtime.addViewFields(details.getCaseTypeId(), details.getReference(), details.getState(), withFields);
      details.setData(withFields);
    } catch (RuntimeException e) {
      log.warn("The task list fields of case {} cannot be added ({}), so the case is shown without them",
          details.getReference(), e.getMessage(), e);
    }
    return cases;
  }

  /**
   * Data store's processor gives each SearchCriteria item a new random id, and a case is projected afresh on every
   * load. The ids would then differ between an event's start and its submit, which CCD reads as items deleted and
   * added: refused for anyone without Delete on SearchCriteria, such as a service's system user. CCD only needs ids
   * unique within a collection, so each is derived from the item's position.
   */
  static Map<String, JsonNode> stabiliseSearchCriteriaIds(Map<String, JsonNode> data) {
    if (data.get(SEARCH_CRITERIA) instanceof ObjectNode criteria) {
      criteria.forEach(items -> {
        for (int i = 0; i < items.size(); i++) {
          if (items.get(i) instanceof ObjectNode item) {
            item.put("id", UUID.nameUUIDFromBytes(String.valueOf(i).getBytes(StandardCharsets.UTF_8)).toString());
          }
        }
      });
    }
    return data;
  }

  private Map<String, CaseViewBinding> buildBindings(List<CaseView<?, ?>> caseViews,
                                                     Map<String, ResolvedCCDConfig<?, ?, ?>> configs) {
    if (caseViews == null || caseViews.isEmpty()) {
      throw new IllegalStateException("At least one CaseView bean is required when running decentralised.");
    }

    Map<String, CaseViewBinding> resolvedBindings = new HashMap<>();

    for (CaseView<?, ?> view : caseViews) {
      Class<?> caseDataType = resolveCaseDataType(view);
      Class<? extends Enum<?>> stateType = resolveStateType(view);
      Set<String> supportedCaseTypes = resolveCaseTypes(view, caseDataType, stateType, configs);

      for (String caseType : supportedCaseTypes) {
        if (!configs.containsKey(caseType)) {
          throw new IllegalStateException(
              "CaseView %s declares unknown case type %s".formatted(view.getClass().getName(), caseType));
        }
        CaseViewBinding previous = resolvedBindings.putIfAbsent(
            caseType,
            new CaseViewBinding(view, caseDataType, stateType)
        );
        if (previous != null) {
          throw new IllegalStateException(
              "Multiple CaseView beans registered for case type %s: %s and %s".formatted(
                  caseType, previous.caseView().getClass().getName(), view.getClass().getName()
              ));
        }
      }
    }

    return Map.copyOf(resolvedBindings);
  }

  private Class<?> resolveCaseDataType(CaseView<?, ?> caseView) {
    Class<?> userClass = ClassUtils.getUserClass(caseView);
    ResolvableType caseViewType = ResolvableType.forClass(userClass).as(CaseView.class);
    Class<?> resolvedCase = caseViewType.getGeneric(0).resolve();
    return resolvedCase != null ? resolvedCase : Map.class;
  }

  private Class<? extends Enum<?>> resolveStateType(CaseView<?, ?> caseView) {
    Class<?> userClass = ClassUtils.getUserClass(caseView);
    ResolvableType caseViewType = ResolvableType.forClass(userClass).as(CaseView.class);
    Class<?> resolvedState = caseViewType.getGeneric(1).resolve();
    if (resolvedState == null || !Enum.class.isAssignableFrom(resolvedState)) {
      throw new IllegalStateException(
          "CaseView implementations must declare an enum state type. Found: %s".formatted(resolvedState));
    }
    @SuppressWarnings("unchecked")
    Class<? extends Enum<?>> enumClass = (Class<? extends Enum<?>>) resolvedState;
    return enumClass;
  }

  private Set<String> resolveCaseTypes(CaseView<?, ?> view,
                                       Class<?> caseDataType,
                                       Class<? extends Enum<?>> stateType,
                                       Map<String, ResolvedCCDConfig<?, ?, ?>> configs) {
    Set<String> explicitCaseTypes = view.caseTypeIds();
    if (!explicitCaseTypes.isEmpty()) {
      return Set.copyOf(explicitCaseTypes);
    }

    Set<String> matched = configs.entrySet().stream()
        .filter(entry -> entry.getValue().getCaseClass().equals(caseDataType)
            && entry.getValue().getStateClass().equals(stateType))
        .map(Map.Entry::getKey)
        .collect(Collectors.toSet());

    if (matched.isEmpty()) {
      throw new IllegalStateException(
          ("Unable to match CaseView %s to any case type. "
              + "Ensure the generics match a registered CCD configuration.")
              .formatted(view.getClass().getName()));
    }

    if (matched.size() > 1) {
      throw new IllegalStateException(
          ("CaseView %s matches multiple case types (%s). "
              + "Provide distinct CaseView beans per case type.")
              .formatted(view.getClass().getName(), String.join(", ", matched)));
    }

    return Set.copyOf(matched);
  }

  private record CaseViewBinding(
      CaseView<?, ?> caseView,
      Class<?> caseDataType,
      Class<? extends Enum<?>> stateType
  ) {}
}
