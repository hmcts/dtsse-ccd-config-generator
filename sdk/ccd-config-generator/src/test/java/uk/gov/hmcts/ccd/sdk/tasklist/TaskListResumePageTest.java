package uk.gov.hmcts.ccd.sdk.tasklist;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.collect.ImmutableSet;
import java.util.List;
import java.util.Map;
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
import uk.gov.hmcts.reform.fpl.enums.State;
import uk.gov.hmcts.reform.fpl.enums.UserRole;

/**
 * A user who leaves a section partway through comes back to the first page they have not answered, not to the
 * section's first page.
 */
@SuppressWarnings({"unchecked", "rawtypes"})
public class TaskListResumePageTest {

  private static final long CASE = 1234L;
  private static final String CASE_TYPE = "TL_RESUME";
  private static final ObjectMapper MAPPER = new ObjectMapper();

  private final InMemoryDraftStore store = new InMemoryDraftStore();

  @Data
  @Builder
  @NoArgsConstructor
  @AllArgsConstructor
  public static class CircumstancesCase {
    @CCD(label = "Claimant circumstances")
    private String claimant;

    @CCD(label = "Defendant circumstances")
    private String defendant;

    @CCD(label = "Only for Wales")
    private String wales;

    @CCD(label = "Anything else?")
    private String notes;

    @CCD(label = "Additional reasons")
    private String reasons;
  }

  private ResolvedCCDConfig<CircumstancesCase, State, UserRole> config() {
    var config = new ResolvedCCDConfig<>(CircumstancesCase.class, State.class, UserRole.class, Map.of(),
        ImmutableSet.copyOf(State.values()));
    var builder = new ConfigBuilderImpl<>(config);
    builder.caseType(CASE_TYPE, "Task list", "Task list case type");
    builder.jurisdiction("TLJ", "Task list jurisdiction", "Jurisdiction");
    builder.decentralisedEvent(TaskListFixtures.EVENT, event -> SubmitResponse.<State>defaultResponse(),
            event -> event.caseData())
        .forStates(State.Open).name("Make a claim").grant(Permission.CRU, UserRole.LOCAL_AUTHORITY)
        .taskList(t -> t.tab("nextSteps")).fields()
        .section("circumstances", "Circumstances", s -> s.entryPage(data -> "claimantPage").completedBy("reasonsPage"))
        .page("claimantPage")
        .mandatory(CircumstancesCase::getClaimant)
        .page("defendantPage")
        .mandatory(CircumstancesCase::getDefendant)
        .page("walesPage")
        .showCondition("claimant=\"WALES\"")
        .mandatory(CircumstancesCase::getWales)
        .page("notesPage")
        .optional(CircumstancesCase::getNotes)
        .page("reasonsPage")
        .mandatory(CircumstancesCase::getReasons);
    return builder.build();
  }

  private String entryPage(String draft) {
    store.put(CASE, TaskListFixtures.EVENT, draft);
    var beans = new DefaultListableBeanFactory();
    beans.registerSingleton("store", store);
    var runtime = new TaskListRuntime(new ResolvedConfigRegistry(List.of(config())), MAPPER,
        (ObjectProvider) beans.getBeanProvider(TaskListDraftStore.class),
        (ObjectProvider) beans.getBeanProvider(TaskListHooks.class));
    return runtime.open(CASE_TYPE, TaskListFixtures.EVENT, CASE, "Open").orElseThrow()
        .viewValues(MAPPER.createObjectNode()).get("circumstancesEntryPage");
  }

  @Test
  public void aSectionLeftPartwayThroughIsEnteredAtTheFirstPageNotAnswered() {
    assertThat(entryPage("""
        {"claimant":"ENGLAND","defendant":"Rent","savedPageIds":["claimantPage","defendantPage"]}"""))
        .isEqualTo("notesPage");
  }

  @Test
  public void aHiddenPageIsPassedOver() {
    assertThat(entryPage("""
        {"claimant":"ENGLAND","savedPageIds":["claimantPage"]}""")).isEqualTo("defendantPage");
  }

  @Test
  public void anOptionalPageTheUserSavedIsAnswered() {
    assertThat(entryPage("""
        {"claimant":"ENGLAND","defendant":"Rent","savedPageIds":["claimantPage","defendantPage","notesPage"]}"""))
        .isEqualTo("reasonsPage");
  }

  @Test
  public void aSectionWithNothingAnsweredIsEnteredAtItsEntryPage() {
    assertThat(entryPage("""
        {"savedPageIds":[]}""")).isEqualTo("claimantPage");
  }

  @Test
  public void aSectionWithEveryPageAnsweredIsEnteredAtItsEntryPage() {
    assertThat(entryPage("""
        {"claimant":"ENGLAND","defendant":"Rent","reasons":"Arrears",
        "savedPageIds":["claimantPage","defendantPage","notesPage","reasonsPage"]}""")).isEqualTo("claimantPage");
  }
}
