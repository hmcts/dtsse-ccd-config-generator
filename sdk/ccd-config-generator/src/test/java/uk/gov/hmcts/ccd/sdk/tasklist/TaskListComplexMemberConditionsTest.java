package uk.gov.hmcts.ccd.sdk.tasklist;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.collect.ImmutableSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;
import uk.gov.hmcts.ccd.sdk.runtime.TaskListRuntime;
import uk.gov.hmcts.ccd.sdk.type.ListValue;
import uk.gov.hmcts.reform.fpl.enums.State;
import uk.gov.hmcts.reform.fpl.enums.UserRole;

/**
 * A complex type's {@code @CCD(showCondition)} on a member is written to ComplexTypes, where Manage Case reads it
 * relative to the complex that holds the member, so the task list must hide the member when it does.
 */
@SuppressWarnings({"unchecked", "rawtypes"})
public class TaskListComplexMemberConditionsTest {

  private static final long CASE = 1234L;
  private static final String CASE_TYPE = "TL_PARTIES";
  private static final ObjectMapper MAPPER = new ObjectMapper();

  private final InMemoryDraftStore store = new InMemoryDraftStore();

  @Data
  @Builder
  @NoArgsConstructor
  @AllArgsConstructor
  public static class PartyCase {
    @CCD(label = "Defendant")
    private Party defendant;

    @CCD(label = "Add another defendant?")
    private String addAnother;

    @CCD(label = "Other defendants")
    private List<ListValue<Party>> others;
  }

  @Data
  @Builder
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Party {
    @CCD(label = "Do you know their name?")
    private String nameKnown;

    @CCD(label = "First name", showCondition = "nameKnown=\"YES\"")
    private String firstName;

    @CCD(label = "Same address as the property?")
    private String sameAddress;

    @CCD(label = "Address", showCondition = "nameKnown=\"YES\" AND sameAddress=\"NO\"")
    private Address address;
  }

  @Data
  @Builder
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Address {
    @CCD(label = "Street")
    private String street;

    @CCD(label = "Town")
    private String town;
  }

  private ResolvedCCDConfig<PartyCase, State, UserRole> config() {
    var config = new ResolvedCCDConfig<>(PartyCase.class, State.class, UserRole.class, Map.of(),
        ImmutableSet.copyOf(State.values()));
    var builder = new ConfigBuilderImpl<>(config);
    builder.caseType(CASE_TYPE, "Task list", "Task list case type");
    builder.jurisdiction("TLJ", "Task list jurisdiction", "Jurisdiction");
    builder.decentralisedEvent(TaskListFixtures.EVENT, event -> SubmitResponse.<State>defaultResponse(),
            event -> event.caseData())
        .forStates(State.Open).name("Make a claim").grant(Permission.CRU, UserRole.LOCAL_AUTHORITY)
        .taskList(t -> t.tab("nextSteps")).fields()
        .section("defendants", "About the defendants", s -> { })
        .page("defendantsPage")
        .complex(PartyCase::getDefendant)
          .mandatory(Party::getNameKnown)
          .mandatory(Party::getFirstName)
          .mandatory(Party::getSameAddress)
          .complex(Party::getAddress)
            .mandatory(Address::getStreet)
            .mandatory(Address::getTown)
            .done()
          .done()
        .mandatory(PartyCase::getAddAnother)
        .list(PartyCase::getOthers, "addAnother=\"YES\"")
          .mandatory(Party::getNameKnown)
          .mandatory(Party::getFirstName)
          .done();
    return builder.build();
  }

  private String defendantsStatus(String draft) {
    store.put(CASE, TaskListFixtures.EVENT, draft);
    var beans = new DefaultListableBeanFactory();
    beans.registerSingleton("store", store);
    var runtime = new TaskListRuntime(new ResolvedConfigRegistry(List.of(config())), MAPPER,
        (ObjectProvider) beans.getBeanProvider(TaskListDraftStore.class),
        (ObjectProvider) beans.getBeanProvider(TaskListHooks.class));
    return runtime.open(CASE_TYPE, TaskListFixtures.EVENT, CASE, "Open").orElseThrow()
        .viewValues(MAPPER.createObjectNode()).get("defendantsStatus");
  }

  @Test
  public void aMandatoryMemberHiddenByItsComplexTypesConditionIsNotAQuestion() {
    assertThat(defendantsStatus("""
        {"defendant":{"nameKnown":"YES","firstName":"Brian","sameAddress":"YES"},"addAnother":"NO",
        "savedPageIds":["defendantsPage"]}""")).isEqualTo("DONE");
  }

  @Test
  public void theConditionIsReadAgainstTheComplexThatHoldsTheMember() {
    assertThat(defendantsStatus("""
        {"defendant":{"nameKnown":"NO","sameAddress":"NO"},"addAnother":"NO",
        "savedPageIds":["defendantsPage"]}""")).isEqualTo("DONE");
  }

  @Test
  public void aMandatoryMemberItsComplexTypeShowsIsStillAQuestion() {
    assertThat(defendantsStatus("""
        {"defendant":{"nameKnown":"YES","firstName":"Brian","sameAddress":"NO"},"addAnother":"NO",
        "savedPageIds":["defendantsPage"]}""")).isNotEqualTo("DONE");
  }

  @Test
  public void theSummaryReadsTheConditionOfACollectionItemsMemberAgainstThatItem() {
    TaskList<PartyCase> taskList = (TaskList<PartyCase>) config().getEvents().get(TaskListFixtures.EVENT)
        .getTaskList();
    PartyCase data = PartyCase.builder()
        .addAnother("YES")
        .others(List.of(
            ListValue.<Party>builder().id("1").value(Party.builder().nameKnown("YES").firstName("Ada").build())
                .build(),
            ListValue.<Party>builder().id("2").value(Party.builder().nameKnown("NO").firstName("Stale").build())
                .build()))
        .build();

    String html = new TaskListSummaryRenderer(MAPPER).render(taskList, data, MAPPER.valueToTree(data), Set.of(),
        (field, value) -> Optional.empty());

    assertThat(html).contains("Ada").doesNotContain("Stale");
  }
}
