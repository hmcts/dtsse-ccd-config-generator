package uk.gov.hmcts.ccd.sdk;

import static uk.gov.hmcts.ccd.sdk.api.Event.ATTACH_SCANNED_DOCS;
import static uk.gov.hmcts.ccd.sdk.api.Event.HANDLE_EVIDENCE;

import com.google.common.base.Strings;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import uk.gov.hmcts.ccd.sdk.api.AccessType;
import uk.gov.hmcts.ccd.sdk.api.AccessType.AccessTypeBuilder;
import uk.gov.hmcts.ccd.sdk.api.AccessTypeRole;
import uk.gov.hmcts.ccd.sdk.api.AccessTypeRole.AccessTypeRoleBuilder;
import uk.gov.hmcts.ccd.sdk.api.Banner;
import uk.gov.hmcts.ccd.sdk.api.CCDAccessGroup;
import uk.gov.hmcts.ccd.sdk.api.CaseCategory.CaseCategoryBuilder;
import uk.gov.hmcts.ccd.sdk.api.CaseRoleToAccessProfile;
import uk.gov.hmcts.ccd.sdk.api.CaseRoleToAccessProfile.CaseRoleToAccessProfileBuilder;
import uk.gov.hmcts.ccd.sdk.api.ComplexTypeAuthorisation;
import uk.gov.hmcts.ccd.sdk.api.DecentralisedConfigBuilder;
import uk.gov.hmcts.ccd.sdk.api.Event;
import uk.gov.hmcts.ccd.sdk.api.EventTypeBuilder;
import uk.gov.hmcts.ccd.sdk.api.HasRole;
import uk.gov.hmcts.ccd.sdk.api.NoticeOfChange.NoticeOfChangeBuilder;
import uk.gov.hmcts.ccd.sdk.api.Permission;
import uk.gov.hmcts.ccd.sdk.api.Search.SearchBuilder;
import uk.gov.hmcts.ccd.sdk.api.SearchCases.SearchCasesBuilder;
import uk.gov.hmcts.ccd.sdk.api.SearchCriteria.SearchCriteriaBuilder;
import uk.gov.hmcts.ccd.sdk.api.SearchParty.SearchPartyBuilder;
import uk.gov.hmcts.ccd.sdk.api.Tab.TabBuilder;
import uk.gov.hmcts.ccd.sdk.api.TabField;
import uk.gov.hmcts.ccd.sdk.api.TypedPropertyGetter;
import uk.gov.hmcts.ccd.sdk.api.callback.PostEventHook;
import uk.gov.hmcts.ccd.sdk.api.callback.Start;
import uk.gov.hmcts.ccd.sdk.api.callback.Submit;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalEventId;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalEventStates;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalSubmitHandler;
import uk.gov.hmcts.ccd.sdk.tasklist.GeneratedPages;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListTab;

public class ConfigBuilderImpl<T, S, R extends HasRole> implements DecentralisedConfigBuilder<T, S, R> {

  private final ResolvedCCDConfig<T, S, R> config;

  /** The length CCD allows an event ID. */
  private static final int MAX_EVENT_ID_LENGTH = 70;

  private final PropertyUtils propertyUtils = new PropertyUtils();

  final Map<String, List<Event.EventBuilder<T, R, S>>> events = Maps.newHashMap();
  private final List<BiConsumer<Event<T, R, S>, Event<T, R, S>>> replacementListeners = Lists.newArrayList();
  final List<TabBuilder<T, R>> tabs = Lists.newArrayList();
  final List<SearchBuilder<T, R>> workBasketResultFields = Lists.newArrayList();
  final List<SearchBuilder<T, R>> workBasketInputFields = Lists.newArrayList();
  final List<SearchBuilder<T, R>> searchResultFields = Lists.newArrayList();
  final List<SearchBuilder<T, R>> searchInputFields = Lists.newArrayList();
  final List<SearchCasesBuilder<T>> searchCaseResultFields = Lists.newArrayList();
  final List<CaseRoleToAccessProfileBuilder<R>> caseRoleToAccessProfiles = Lists.newArrayList();
  final List<CaseCategoryBuilder<R>> categories = Lists.newArrayList();
  final List<AccessTypeBuilder> accessTypes = Lists.newArrayList();
  final List<AccessTypeRoleBuilder> accessTypeRoles = Lists.newArrayList();
  final List<SearchCriteriaBuilder> searchCriteria = Lists.newArrayList();
  final List<SearchPartyBuilder> searchParty = Lists.newArrayList();
  final Set<R> omitHistoryForRoles = new HashSet<>();
  final List<ComplexTypeAuthorisation<R>> complexTypeAuthorisations = Lists.newArrayList();
  private NoticeOfChangeBuilder<T, R> noticeOfChangeBuilder;

  public ConfigBuilderImpl(ResolvedCCDConfig<T, S, R> config) {
    this.config = config;
  }

  <X, Y> List<Y> buildBuilders(Collection<X> c, Function<X, Y> f) {
    return c.stream().map(f).collect(Collectors.toList());
  }

  public ResolvedCCDConfig<T, S, R> build() {
    config.events = withStartAgainEvents(getEvents());
    config.tabs = buildBuilders(tabs, TabBuilder::build);
    addTaskListTabs();
    config.workBasketResultFields = buildBuilders(workBasketResultFields, SearchBuilder::build);
    config.workBasketInputFields = buildBuilders(workBasketInputFields, SearchBuilder::build);
    config.searchResultFields = buildBuilders(searchResultFields, SearchBuilder::build);
    config.searchInputFields = buildBuilders(searchInputFields, SearchBuilder::build);
    config.searchCaseResultFields = buildBuilders(searchCaseResultFields, SearchCasesBuilder::build);
    config.rolesWithNoHistory = omitHistoryForRoles.stream().map(HasRole::getRole).collect(Collectors.toSet());
    config.caseRoleToAccessProfiles = buildBuilders(caseRoleToAccessProfiles, CaseRoleToAccessProfileBuilder::build);
    config.categories = buildBuilders(categories, CaseCategoryBuilder::build);
    config.accessTypes = buildBuilders(accessTypes, AccessTypeBuilder::build);
    config.accessTypeRoles = buildBuilders(accessTypeRoles, AccessTypeRoleBuilder::build);
    deriveAccessTypesFromRoles();
    config.searchCriteria = buildBuilders(searchCriteria, SearchCriteriaBuilder::build);
    config.searchParties = buildBuilders(searchParty, SearchPartyBuilder::build);
    config.noticeOfChange = noticeOfChangeBuilder == null ? null : noticeOfChangeBuilder.build(config.caseType);
    config.complexTypeAuthorisations = Lists.newArrayList(complexTypeAuthorisations);

    return config;
  }

  /**
   * Draws each task list event's task list on its tab, adding the tab when the service has not declared it.
   */
  private void addTaskListTabs() {
    var taskListEvents = config.events.values().stream().filter(event -> event.getTaskList() != null).toList();
    Map<String, String> generatedFields = new HashMap<>();
    Map<String, List<String>> shownConditionsOfCreatedTabs = new LinkedHashMap<>();
    Set<String> caseFields = caseFieldIds();
    for (Event<T, R, S> event : taskListEvents) {
      var taskList = event.getTaskList();
      TaskListTab.fieldTypes(taskList).keySet().forEach(field -> {
        if (field.length() > TaskListTab.MAX_FIELD_ID_LENGTH) {
          throw new IllegalStateException(("Task list field '%s' of event '%s' is longer than the %d characters CCD"
              + " allows a case field ID; shorten the event or section id").formatted(field, event.getId(),
              TaskListTab.MAX_FIELD_ID_LENGTH));
        }
        String owner = generatedFields.put(field, event.getId());
        if (owner != null) {
          throw new IllegalStateException(("Task list field '%s' of event '%s' is also generated for event '%s';"
              + " section ids must be unique across the task list events of a case type, once camel-cased, and so must"
              + " the event ids")
              .formatted(field, event.getId(), owner));
        }
        if (caseFields.contains(field)) {
          throw new IllegalStateException(("Task list field '%s' of event '%s' clashes with a case field of the"
              + " same name; rename the section or event").formatted(field, event.getId()));
        }
      });
      var existing = config.tabs.stream().filter(candidate -> candidate.getTabID().equals(taskList.getTabId()))
          .findFirst();
      var tab = existing.orElseGet(() -> {
        var created = TabBuilder.<T, R>builder(config.caseClass, propertyUtils)
            .tabID(taskList.getTabId()).labelText(taskList.getTabLabel()).build();
        config.tabs.add(created);
        shownConditionsOfCreatedTabs.put(created.getTabID(), new ArrayList<>());
        return created;
      });
      TaskListTab.addTo(tab, taskList, config.jurId, config.caseType).forEach(field -> {
        if (field.getId().length() > TaskListTab.MAX_FIELD_ID_LENGTH) {
          throw new IllegalStateException(("Task list field '%s' of event '%s' is longer than the %d characters CCD"
              + " allows a case field ID; shorten the event or section id").formatted(field.getId(), event.getId(),
              TaskListTab.MAX_FIELD_ID_LENGTH));
        }
      });
      addConditionsTab(event);
      Optional.ofNullable(shownConditionsOfCreatedTabs.get(tab.getTabID())).ifPresent(conditions -> {
        conditions.add(TaskListTab.shownCondition(taskList));
        event.getGrants().keySet().stream().filter(role -> !event.getHistoryOnlyRoles().contains(role.getRole()))
            .forEach(tab.getReadRoles()::add);
      });
    }
    checkGeneratedLabels(taskListEvents, generatedFields.keySet());
    config.tabs.forEach(tab -> tab.getFields().stream()
        .filter(field -> TaskListTab.isMarker(field.getId()))
        .findFirst().ifPresent(field -> {
          throw new IllegalStateException(("Tab '%s' places a task list with %s, but no event with that id declares"
              + " a taskList(...) on that tab").formatted(tab.getTabID(), field.getId()));
        }));
    // A tab the SDK created holds nothing but task lists, so it is shown only while one is, and its fields are
    // readable only by the roles that can use the events, so CCD drops the tab for everyone else. A tab the service
    // declared stays as it is: the labels' own conditions need a status, which only a shown task list has.
    shownConditionsOfCreatedTabs.forEach((tabId, conditions) -> config.tabs.stream()
        .filter(tab -> tab.getTabID().equals(tabId))
        .forEach(tab -> tab.setShowCondition(String.join(" OR ", conditions))));
  }

  /**
   * Adds the never-shown tab that gives Manage Case the values that the event's show conditions read from other
   * pages, readable only by the roles that can use the event, as these are answers other users need not see. A field
   * the service already has on a tab is left out, as the case view holds its value already.
   */
  private void addConditionsTab(Event<T, R, S> event) {
    var taskList = event.getTaskList();
    Set<String> onTabs = config.tabs.stream().flatMap(tab -> tab.getFields().stream()).map(TabField::getId)
        .collect(Collectors.toSet());
    var fields = TaskListTab.conditionFields(taskList).stream().filter(field -> !onTabs.contains(field.getId()))
        .toList();
    if (fields.isEmpty()) {
      return;
    }
    String tabId = TaskListTab.conditionsTabId(taskList);
    if (config.tabs.stream().anyMatch(candidate -> candidate.getTabID().equals(tabId))) {
      throw new IllegalStateException(("Event '%s' task list generates the tab '%s', but the service declares a tab"
          + " with that ID").formatted(event.getId(), tabId));
    }
    var tab = TabBuilder.<T, R>builder(config.caseClass, propertyUtils)
        .tabID(tabId).labelText("Task list conditions").build();
    tab.setShowCondition(TaskListTab.NEVER_SHOW);
    tab.getFields().addAll(fields);
    event.getGrants().keySet().stream().filter(role -> !event.getHistoryOnlyRoles().contains(role.getRole()))
        .forEach(tab.getReadRoles()::add);
    config.tabs.add(tab);
  }

  /**
   * Adds the event each task list with start again declares, for the same states and roles.
   */
  private ImmutableMap<String, Event<T, R, S>> withStartAgainEvents(ImmutableMap<String, Event<T, R, S>> built) {
    Map<String, Event<T, R, S>> all = new LinkedHashMap<>(built);
    for (Event<T, R, S> event : built.values()) {
      var taskList = event.getTaskList();
      if (taskList == null || taskList.getStartAgain() == null) {
        continue;
      }
      String id = TaskListTab.startAgainEventId(taskList);
      if (all.containsKey(id)) {
        throw new IllegalStateException(("Event '%s' declares start again, which generates the event '%s', but the"
            + " service declares an event with that ID").formatted(event.getId(), id));
      }
      if (id.length() > MAX_EVENT_ID_LENGTH) {
        throw new IllegalStateException(("Event '%s' declares start again, which generates the event '%s', longer"
            + " than the %d characters CCD allows an event ID; shorten the event ID").formatted(event.getId(), id,
            MAX_EVENT_ID_LENGTH));
      }
      all.put(id, GeneratedPages.startAgainEvent(event, taskList, config.caseClass, propertyUtils));
    }
    return ImmutableMap.copyOf(all);
  }

  /**
   * The labels the generated pages hold are case fields too, so they must fit CCD's limit and be named by nothing else:
   * not a case field, not another generated field, not a field another event declares.
   */
  private void checkGeneratedLabels(List<Event<T, R, S>> taskListEvents, Set<String> generatedFields) {
    Set<String> classFields = caseClassFieldIds();
    Map<String, Set<String>> declaredBy = new HashMap<>();
    config.events.values().forEach(event -> event.getFields().getExplicitFields().forEach(field ->
        declaredBy.computeIfAbsent(field.build().getId(), id -> new HashSet<>()).add(event.getId())));
    for (Event<T, R, S> event : taskListEvents) {
      var taskList = event.getTaskList();
      List<String> labels = new ArrayList<>();
      if (taskList.getSummaryPage() != null) {
        labels.add(GeneratedPages.summaryIntroLabel(event.getId()));
        labels.add(GeneratedPages.summaryAnswersLabel(event.getId()));
        labels.add(GeneratedPages.summaryNotReadyLabel(event.getId()));
      }
      if (taskList.getStartAgain() != null) {
        labels.add(GeneratedPages.startAgainWarningLabel(event.getId()));
      }
      for (String label : labels) {
        if (label.length() > TaskListTab.MAX_FIELD_ID_LENGTH) {
          throw new IllegalStateException(("Task list field '%s' of event '%s' is longer than the %d characters CCD"
              + " allows a case field ID; shorten the event id").formatted(label, event.getId(),
              TaskListTab.MAX_FIELD_ID_LENGTH));
        }
        boolean declaredElsewhere = declaredBy.getOrDefault(label, Set.of()).size() > 1;
        if (classFields.contains(label) || generatedFields.contains(label) || declaredElsewhere) {
          throw new IllegalStateException(("Task list field '%s' of event '%s' clashes with another field of the"
              + " same name; rename the event").formatted(label, event.getId()));
        }
      }
    }
  }

  private Set<String> caseClassFieldIds() {
    Set<String> ids = new HashSet<>();
    FieldUtils.walkCaseFields(config.caseClass, "", null, (context, field) -> context,
        (field, prefix, context) -> ids.add(FieldUtils.getFieldId(field, prefix)));
    return ids;
  }

  private Set<String> caseFieldIds() {
    Set<String> ids = caseClassFieldIds();
    config.events.values().forEach(event -> event.getFields().getExplicitFields()
        .forEach(field -> ids.add(field.build().getId())));
    return ids;
  }

  @Override
  public EventTypeBuilderImpl<T, R, S> event(final String id) {
    return new EventTypeBuilderImpl<>(config, events, id, null, null);
  }

  @Override
  public EventTypeBuilder<T, R, S> decentralisedEvent(String id, Submit<T, S> submitHandler) {
    return new EventTypeBuilderImpl<>(config, events, id, submitHandler, null);
  }

  @Override
  public EventTypeBuilder<T, R, S> decentralisedEvent(String id, Submit<T, S> submitHandler, Start<T, S> startHandler) {
    return new EventTypeBuilderImpl<>(config, events, id, submitHandler, startHandler);
  }

  @Override
  public <O, I> ExternalEventStates<T, R, S, O, I> externalEvent(ExternalEventId<O, I> id,
                                                          ExternalSubmitHandler<S, I> submitHandler) {
    return new ExternalEventBuilderImpl<>(config, events, id, submitHandler);
  }


  @Override
  public EventTypeBuilderImpl<T, R, S> attachScannedDocEvent() {
    return new BulkScanEventTypeBuilderImpl<>(config, events, ATTACH_SCANNED_DOCS, "Attach scanned docs");
  }

  @Override
  public EventTypeBuilderImpl<T, R, S> handleSupplementaryEvent() {
    return new BulkScanEventTypeBuilderImpl<>(config, events, HANDLE_EVIDENCE, "Handle supplementary evidence");
  }

  @Override
  public void caseType(String caseType, String name, String desc) {
    config.caseType = caseType;
    config.caseName = name;
    config.caseDesc = desc;
  }

  @Override
  public void jurisdiction(String id, String name, String description) {
    config.jurId = id;
    config.jurName = name;
    config.jurDesc = description;
  }

  @Override
  public void stateLabel(String stateId, String label) {
    config.stateLabel(stateId, label);
  }

  @Override
  public void shutterService() {
    config.shutterService = true;
  }

  @Override
  public void shutterService(R... roles) {
    config.shutterServiceForRoles.addAll(Set.of(roles));
  }

  @Override
  public void shutterServiceExclude(R... roles) {
    config.shutterServiceExcludedRoles.addAll(Set.of(roles));
  }

  @Override
  public void explicitStateGrants() {
    config.explicitStateGrants = true;
  }

  @Override
  public void tabsRespectDeclaredFieldAccess() {
    config.tabsRespectDeclaredFieldAccess = true;
  }

  @Override
  public void noCaseHistoryTab() {
    config.noCaseHistoryTab = true;
  }

  @Override
  public void emitCaseRoleJurisdiction() {
    config.emitCaseRoleJurisdiction = true;
  }

  @Override
  public void jurisdictionShuttered() {
    config.jurisdictionShuttered = true;
  }

  @Override
  public void enableForDeletion() {
    config.enableForDeletion = true;
  }

  @Override
  public void printableDocumentsUrl(String url) {
    config.printableDocumentsUrl = Strings.nullToEmpty(url);
  }

  @Override
  public void omitHistoryForRoles(R... roles) {
    omitHistoryForRoles.addAll(Set.of(roles));
  }

  @Override
  public void grant(S state, Set<Permission> permissions, R... roles) {
    for (R role : roles) {
      config.stateRolePermissions.put(state, role, permissions);
    }
  }

  @Override
  public TabBuilder<T, R> tab(String tabId, String tabLabel) {
    TabBuilder<T, R> result = (TabBuilder<T, R>) TabBuilder.builder(config.caseClass,
        propertyUtils).tabID(tabId).labelText(tabLabel);
    tabs.add(result);
    return result;
  }

  @Override
  public SearchBuilder<T, R> workBasketResultFields() {
    return registerSearchBuilder(workBasketResultFields);
  }

  @Override
  public SearchBuilder<T, R> workBasketInputFields() {
    return registerSearchBuilder(workBasketInputFields);
  }

  @Override
  public SearchBuilder<T, R> searchResultFields() {
    return registerSearchBuilder(searchResultFields);
  }

  @Override
  public SearchBuilder<T, R> searchInputFields() {
    return registerSearchBuilder(searchInputFields);
  }

  @Override
  public SearchCasesBuilder<T> searchCasesFields() {
    return registerSearchCasesBuilder(searchCaseResultFields);
  }


  @Override
  public void setCallbackHost(String s) {
    config.callbackHost = s;
  }

  @Override
  public void hmctsServiceId(String value) {
    config.hmctsServiceId = value;
  }

  @Override
  public void addPreEventHook(
      Function<Map<String, Object>, Map<String, Object>> hook) {
    config.preEventHooks.add(hook);
  }

  @Override
  public void addPostEventHook(PostEventHook<T, S> hook) {
    config.postEventHooks.add(hook);
  }

  @Override
  public CaseRoleToAccessProfileBuilder<R> caseRoleToAccessProfile(R caseRole) {
    var builder = CaseRoleToAccessProfileBuilder.<R>builder(caseRole);
    caseRoleToAccessProfiles.add(builder);
    return builder;
  }

  @Override
  public CaseRoleToAccessProfileBuilder<R> roleToAccessProfile(String roleName) {
    var builder = CaseRoleToAccessProfileBuilder.<R>builder(roleName);
    caseRoleToAccessProfiles.add(builder);
    return builder;
  }

  @Override
  public CaseCategoryBuilder<R> categories(R caseRole) {
    var builder = CaseCategoryBuilder.builder(caseRole);
    categories.add(builder);
    return builder;
  }

  @Override
  public AccessTypeBuilder accessType(String accessTypeId) {
    var builder = AccessTypeBuilder.builder(accessTypeId);
    accessTypes.add(builder);
    return builder;
  }

  @Override
  public AccessTypeRoleBuilder accessTypeRole(String accessTypeId) {
    var builder = AccessTypeRoleBuilder.builder(accessTypeId);
    accessTypeRoles.add(builder);
    return builder;
  }

  /**
   * Translate any {@link CCDAccessGroup} attached to a role enum constant into the same
   * {@code AccessType} / {@code AccessTypeRole} model objects the explicit builder calls produce,
   * so the existing generators emit identical JSON. Explicit builder rows take precedence: an
   * access type already configured via {@link #accessType} is not re-added.
   *
   * <p>Each attaching role also gets a {@code RoleToAccessProfiles} row, resolving to the role's own
   * name. The definition store does not validate
   * {@code GroupRoleName} against that sheet, so an unmapped group role imports cleanly and then
   * grants nothing at runtime; deriving the row makes that failure impossible rather than silent. A
   * row the config already declared for the same role wins, so a team needing non-default
   * authorisations or access profiles can still declare it by hand.
   *
   * <p>An access type is keyed on {@code (accessTypeId, organisationProfileId)} throughout, matching
   * the definition store: {@code AccessTypesValidator} groups by
   * {@code AccessTypeEntity.UniqueIdentifier(caseType, jurisdiction, accessTypeId,
   * organisationProfileId)}. Keying on {@code accessTypeId} alone silently drops the same logical
   * access type offered to a second organisation profile.
   */
  private void deriveAccessTypesFromRoles() {
    R[] roles = config.getRoleClass().getEnumConstants();
    if (roles == null) {
      return;
    }

    Set<List<String>> existingAccessTypeKeys = config.accessTypes.stream()
        .map(ConfigBuilderImpl::accessTypeKey)
        .collect(Collectors.toCollection(HashSet::new));
    Set<String> mappedRoleNames = config.caseRoleToAccessProfiles.stream()
        .map(CaseRoleToAccessProfile::getRoleName)
        .collect(Collectors.toCollection(HashSet::new));

    Map<List<String>, AccessType> derivedAccessTypes = new LinkedHashMap<>();
    List<AccessTypeRole> derivedRoles = Lists.newArrayList();

    for (R role : roles) {
      for (CCDAccessGroup group : role.getAccessGroups()) {
        if (group == null) {
          continue;
        }

        List<String> key = List.of(group.getAccessTypeId(),
            Strings.nullToEmpty(group.getOrganisationProfileId()));
        if (!existingAccessTypeKeys.contains(key)) {
          derivedAccessTypes.putIfAbsent(key, AccessType.builder()
              .accessTypeId(group.getAccessTypeId())
              .organisationProfileId(group.getOrganisationProfileId())
              .accessMandatory(group.isAccessMandatory())
              .accessDefault(group.isAccessDefault())
              .display(group.isDisplay())
              .description(group.getDescription())
              .hintText(group.getHintText())
              .displayOrder(group.getDisplayOrder())
              .liveTo(group.getLiveTo())
              .build());
        }

        AccessTypeRoleBuilder rowBuilder = AccessTypeRole.builder()
            .accessTypeId(group.getAccessTypeId())
            .organisationProfileId(group.getOrganisationProfileId())
            .caseAssignedRoleField(group.getCaseAssignedRoleField())
            .groupAccessEnabled(group.isGroupAccessEnabled())
            .caseAccessGroupIdTemplate(group.getCaseAccessGroupIdTemplate())
            .liveTo(group.getLiveTo());
        if (group.isGroupAccessEnabled()) {
          rowBuilder.groupRoleName(role.getRole());
        } else {
          rowBuilder.organisationalRoleName(role.getRole());
        }
        derivedRoles.add(rowBuilder.build());

        if (mappedRoleNames.add(role.getRole())) {
          config.caseRoleToAccessProfiles.add(
              CaseRoleToAccessProfileBuilder.<R>builder(role).build());
        }
      }
    }

    config.accessTypes.addAll(derivedAccessTypes.values());
    config.accessTypeRoles.addAll(derivedRoles);
  }

  private static List<String> accessTypeKey(AccessType accessType) {
    return List.of(accessType.getAccessTypeId(),
        Strings.nullToEmpty(accessType.getOrganisationProfileId()));
  }

  @Override
  public SearchCriteriaBuilder searchCriteria() {
    var builder = SearchCriteriaBuilder.builder();
    searchCriteria.add(builder);
    return builder;
  }

  @Override
  public SearchPartyBuilder searchParty() {
    var builder = SearchPartyBuilder.builder();
    searchParty.add(builder);
    return builder;
  }

  @Override
  public NoticeOfChangeBuilder<T, R> noticeOfChange() {
    if (noticeOfChangeBuilder == null) {
      noticeOfChangeBuilder = new NoticeOfChangeBuilder<>(config.caseClass, propertyUtils);
    }
    return noticeOfChangeBuilder;
  }

  @Override
  public void banner(boolean enabled, String description, String url, String urlText) {
    config.banner = Banner.builder()
        .enabled(enabled)
        .description(description)
        .url(url)
        .urlText(urlText)
        .build();
  }

  @Override
  public void grantComplexType(TypedPropertyGetter<T, ?> field, String listElementCode,
                               Set<Permission> permissions, R... roles) {
    String caseFieldId = propertyUtils.getPropertyName(config.caseClass, field);
    for (R role : roles) {
      complexTypeAuthorisations.add(
          new ComplexTypeAuthorisation<>(caseFieldId, listElementCode, permissions, role));
    }
  }

  private SearchBuilder<T, R> registerSearchBuilder(List<SearchBuilder<T, R>> target) {
    SearchBuilder<T, R> builder = SearchBuilder.builder(config.caseClass, propertyUtils);
    target.add(builder);
    return builder;
  }

  private SearchCasesBuilder<T> registerSearchCasesBuilder(List<SearchCasesBuilder<T>> target) {
    SearchCasesBuilder<T> builder = SearchCasesBuilder.builder(config.caseClass, propertyUtils);
    target.add(builder);
    return builder;
  }

  /**
   * Internal hook for the JSON runtime; deliberately absent from ConfigBuilder.
   * Listeners receive the replaced event and its replacement whenever a later
   * config redefines an event ID.
   */
  public void onEventReplaced(BiConsumer<Event<T, R, S>, Event<T, R, S>> listener) {
    replacementListeners.add(listener);
  }

  ImmutableMap<String, Event<T, R, S>> getEvents() {
    Map<String, Event<T, R, S>> result = Maps.newHashMap();
    for (Map.Entry<String, List<Event.EventBuilder<T, R, S>>> cell : events.entrySet()) {
      Event<T, R, S> previous = null;
      for (Event.EventBuilder<T, R, S> builder : cell.getValue()) {
        Event<T, R, S> event = builder.doBuild();
        if (previous != null) {
          for (BiConsumer<Event<T, R, S>, Event<T, R, S>> listener : replacementListeners) {
            listener.accept(previous, event);
          }
        }
        result.put(event.getId(), event);
        previous = event;
      }
    }

    return ImmutableMap.copyOf(result);
  }

}
