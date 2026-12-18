package uk.gov.hmcts.ccd.sdk.tasklist;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.collect.ImmutableSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.junit.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import uk.gov.hmcts.ccd.sdk.ConfigBuilderImpl;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.api.CCD;
import uk.gov.hmcts.ccd.sdk.api.Permission;
import uk.gov.hmcts.ccd.sdk.api.Tab;
import uk.gov.hmcts.ccd.sdk.api.TabField;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;
import uk.gov.hmcts.ccd.sdk.runtime.TaskListRuntime;
import uk.gov.hmcts.reform.fpl.enums.State;
import uk.gov.hmcts.reform.fpl.enums.UserRole;

/**
 * Manage Case reads a field's show condition against the case as viewed and the fields of the pages visited in the
 * session. A user who enters a task list event at a later page has visited none of the pages before it, so the case
 * view must hold the values those conditions read, as the task list works them out.
 */
@SuppressWarnings({"unchecked", "rawtypes"})
public class TaskListOtherPageConditionsTest {

  private static final long CASE = 1234L;
  private static final String CASE_TYPE = "TL_TENANCY";
  private static final ObjectMapper MAPPER = new ObjectMapper();

  private final InMemoryDraftStore store = new InMemoryDraftStore();

  @Data
  @Builder
  @NoArgsConstructor
  @AllArgsConstructor
  public static class TenancyCase {
    @CCD(label = "Claimant type")
    private String claimantType;

    @CCD(label = "Private landlord")
    private String privateLandlord;

    @CCD(label = "Tenancy type")
    private String socialTenancyType;

    @CCD(label = "Tenancy type")
    private String privateTenancyType;

    @CCD(label = "Start date")
    private String startDate;
  }

  public static class TenancyHooks implements TaskListHooks<TenancyCase> {
    @Override
    public void deriveRouting(TenancyCase data) {
      data.setPrivateLandlord("PRIVATE_LANDLORD".equals(data.getClaimantType()) ? "Yes" : "No");
    }
  }

  private ResolvedCCDConfig<TenancyCase, State, UserRole> config() {
    return config(builder -> { });
  }

  private ResolvedCCDConfig<TenancyCase, State, UserRole> config(
      Consumer<ConfigBuilderImpl<TenancyCase, State, UserRole>> serviceTabs) {
    var config = new ResolvedCCDConfig<>(TenancyCase.class, State.class, UserRole.class, Map.of(),
        ImmutableSet.copyOf(State.values()));
    var builder = new ConfigBuilderImpl<>(config);
    builder.caseType(CASE_TYPE, "Task list", "Task list case type");
    builder.jurisdiction("TLJ", "Task list jurisdiction", "Jurisdiction");
    serviceTabs.accept(builder);
    builder.decentralisedEvent(TaskListFixtures.EVENT, event -> SubmitResponse.<State>defaultResponse(),
            event -> event.caseData())
        .forStates(State.Open).name("Make a claim").grant(Permission.CRU, UserRole.LOCAL_AUTHORITY)
        .taskList(t -> t.tab("nextSteps")).fields()
        .section("aboutYou", "About you", s -> { })
        .page("claimantTypePage")
        .readonly(TenancyCase::getPrivateLandlord, TaskListTab.NEVER_SHOW, true)
        .mandatory(TenancyCase::getClaimantType)
        .section("tenancy", "About the tenancy", s -> { })
        .page("tenancyPage")
        .mandatory(TenancyCase::getSocialTenancyType, "privateLandlord!=\"Yes\"")
        .mandatory(TenancyCase::getPrivateTenancyType, "privateLandlord=\"Yes\"")
        .optional(TenancyCase::getStartDate, "socialTenancyType=\"*\" OR privateTenancyType=\"*\"");
    return builder.build();
  }

  private Map<String, JsonNode> viewedCase(String draft) {
    store.put(CASE, TaskListFixtures.EVENT, draft);
    var beans = new DefaultListableBeanFactory();
    beans.registerSingleton("store", store);
    beans.registerSingleton("hooks", new TenancyHooks());
    var runtime = new TaskListRuntime(new ResolvedConfigRegistry(List.of(config())), MAPPER,
        (ObjectProvider) beans.getBeanProvider(TaskListDraftStore.class),
        (ObjectProvider) beans.getBeanProvider(TaskListHooks.class));
    Map<String, JsonNode> projected = new HashMap<>();
    runtime.addViewFields(CASE_TYPE, CASE, "Open", projected);
    return projected;
  }

  private Tab<TenancyCase, UserRole> conditionsTab() {
    return config().getTabs().stream()
        .filter(tab -> tab.getTabID().equals("makeClaimTaskListConditions")).findFirst().orElseThrow();
  }

  @Test
  public void aHiddenTabHoldsTheFieldsThatConditionsOnOtherPagesRead() {
    Tab<TenancyCase, UserRole> tab = conditionsTab();

    assertThat(tab.getShowCondition()).isEqualTo(TaskListTab.NEVER_SHOW);
    assertThat(tab.getFields()).extracting(TabField::getId).containsExactly("privateLandlord");
    assertThat(tab.getFields()).extracting(TabField::getShowCondition).containsOnly(TaskListTab.NEVER_SHOW);
  }

  @Test
  public void aFieldTheServiceHasOnATabAlreadyGivesNoHiddenTab() {
    var config = config(builder -> builder.tab("hidden", "Hidden").field("privateLandlord"));

    assertThat(config.getTabs()).extracting(Tab::getTabID).doesNotContain("makeClaimTaskListConditions");
  }

  @Test
  public void onlyTheRolesOfTheEventCanReadTheHiddenTab() {
    assertThat(conditionsTab().getReadRoles()).containsExactly(UserRole.LOCAL_AUTHORITY);
  }

  @Test
  public void theTaskListTabDoesNotHoldTheConditionFields() {
    List<TabField> fields = config().getTabs().stream().filter(tab -> tab.getTabID().equals("nextSteps"))
        .findFirst().orElseThrow().getFields();

    assertThat(fields).extracting(TabField::getId).doesNotContain("privateLandlord");
  }

  @Test
  public void theCaseViewHoldsTheRoutingTheServiceDerivesFromTheDraft() {
    Map<String, JsonNode> viewed = viewedCase("""
        {"claimantType":"PRIVATE_LANDLORD","savedPageIds":["claimantTypePage"]}""");

    assertThat(viewed.get("privateLandlord").asText()).isEqualTo("Yes");
    assertThat(viewed.get("tenancyEntryPage").asText()).isEqualTo("tenancyPage");
  }

  @Test
  public void theCaseViewHoldsOnlyTheKeysThatConditionsOnOtherPagesRead() {
    Map<String, JsonNode> viewed = viewedCase("""
        {"claimantType":"PRIVATE_LANDLORD","privateTenancyType":"ASSURED","savedPageIds":["claimantTypePage"]}""");

    assertThat(viewed).doesNotContainKeys("claimantType", "privateTenancyType");
  }
}
