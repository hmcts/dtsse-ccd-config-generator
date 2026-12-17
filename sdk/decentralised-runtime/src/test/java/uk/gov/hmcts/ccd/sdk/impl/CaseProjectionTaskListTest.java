package uk.gov.hmcts.ccd.sdk.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.collect.ImmutableSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.support.SimpleTransactionStatus;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedCaseDetails;
import uk.gov.hmcts.ccd.domain.model.definition.CaseDetails;
import uk.gov.hmcts.ccd.sdk.CaseView;
import uk.gov.hmcts.ccd.sdk.CaseViewRequest;
import uk.gov.hmcts.ccd.sdk.ConfigBuilderImpl;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.api.CCD;
import uk.gov.hmcts.ccd.sdk.api.HasRole;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;
import uk.gov.hmcts.ccd.sdk.runtime.TaskListRuntime;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListDraftChanges;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListDraftStore;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListHooks;

/**
 * The case view is projected through the real task list runtime. Only the case table is stood in for, as reading it
 * needs the database that the full-stack tests cover.
 */
class CaseProjectionTaskListTest {

  enum Phase {
    Open
  }

  enum Role implements HasRole {
    CASEWORKER;

    @Override
    public String getRole() {
      return "caseworker";
    }

    @Override
    public String getCaseTypePermissions() {
      return "CRU";
    }
  }

  static class Claim {
    @CCD(label = "Country")
    private String country;

    public String getCountry() {
      return country;
    }

    public void setCountry(String country) {
      this.country = country;
    }
  }

  static class ClaimView implements CaseView<Claim, Phase> {
    @Override
    public Claim getCase(CaseViewRequest<Phase> request, Claim blobCase) {
      return blobCase;
    }
  }

  static class NoDrafts implements TaskListDraftStore {
    @Override
    public Optional<String> load(long caseReference, String eventId) {
      return Optional.empty();
    }

    @Override
    public void patch(long caseReference, String eventId, TaskListDraftChanges changes) {
    }

    @Override
    public void reset(long caseReference, String eventId) {
    }
  }

  private final CaseDataRepository repository = mock(CaseDataRepository.class);
  private final DefaultListableBeanFactory managers = new DefaultListableBeanFactory();
  private CaseProjectionService service;

  @BeforeEach
  @SuppressWarnings({"unchecked", "rawtypes"})
  void setUp() {
    var config = new ResolvedCCDConfig<>(Claim.class, Phase.class, Role.class, Map.of(),
        ImmutableSet.of(Phase.Open));
    var builder = new ConfigBuilderImpl<>(config);
    builder.caseType("TL", "Task list", "Task list");
    builder.jurisdiction("TLJ", "Task list", "Jurisdiction");
    builder.decentralisedEvent("makeClaim", event -> SubmitResponse.<Phase>defaultResponse())
        .forStates(Phase.Open).name("Make a claim")
        .taskList(list -> list.tab("nextSteps")).fields()
        .section("about-you", "About you", section -> { })
        .page("aboutPage").mandatory(Claim::getCountry);
    var registry = new ResolvedConfigRegistry(List.of(builder.build()));
    var mapper = new ObjectMapper();
    var beans = new DefaultListableBeanFactory();
    beans.registerSingleton("store", new NoDrafts());
    var runtime = new TaskListRuntime(registry, mapper, (ObjectProvider) beans.getBeanProvider(TaskListDraftStore.class),
        (ObjectProvider) beans.getBeanProvider(TaskListHooks.class));
    var runtimes = new DefaultListableBeanFactory();
    runtimes.registerSingleton("runtime", runtime);
    var definitions = mock(DefinitionRegistry.class);
    when(definitions.find(any())).thenReturn(Optional.empty());
    service = new CaseProjectionService(repository, mapper, List.of(new ClaimView()), registry, definitions,
        (ObjectProvider) runtimes.getBeanProvider(TaskListRuntime.class), (ObjectProvider) managers.getBeanProvider(PlatformTransactionManager.class));
    when(repository.getCase(anyLong())).thenAnswer(call -> stored(call.getArgument(0)));
    when(repository.getCases(any())).thenAnswer(call -> ((List<Long>) call.getArgument(0)).stream()
        .map(CaseProjectionTaskListTest::stored).toList());
  }

  private static DecentralisedCaseDetails stored(long reference) {
    var details = new CaseDetails();
    details.setReference(reference);
    details.setCaseTypeId("TL");
    details.setState("Open");
    details.setData(new HashMap<>());
    var raw = new DecentralisedCaseDetails();
    raw.setCaseDetails(details);
    return raw;
  }

  private static Map<String, JsonNode> dataOf(DecentralisedCaseDetails projected) {
    return projected.getCaseDetails().getData();
  }

  @Test
  void aSingleCaseRequestIsACaseViewAndGetsTheTaskListFields() {
    var cases = service.load(List.of(1L));

    assertThat(dataOf(cases.get(0))).containsEntry("aboutYouStatus", new ObjectMapper().getNodeFactory()
        .textNode("AVAILABLE")).containsKey("aboutYouEntryPage");
  }

  @Test
  void aRequestForSeveralCasesDoesNotGetThem() {
    var cases = service.load(List.of(1L, 2L));

    assertThat(cases).allSatisfy(projected -> assertThat(dataOf(projected)).doesNotContainKey("aboutYouStatus"));
  }

  @Test
  void theSnapshotOfASubmittedEventDoesNotGetThem() {
    assertThat(dataOf(service.load(1L))).doesNotContainKey("aboutYouStatus");
  }

  @Test
  void theTaskListFieldsAreAddedInANestedTransactionSoAFailureCannotPoisonTheCaseView() {
    var manager = mock(PlatformTransactionManager.class);
    var definition = new java.util.concurrent.atomic.AtomicReference<TransactionDefinition>();
    when(manager.getTransaction(any())).thenAnswer(call -> {
      definition.set(call.getArgument(0));
      return new SimpleTransactionStatus();
    });
    doThrow(new UnexpectedRollbackException("the store marked the transaction rollback-only"))
        .when(manager).commit(any());
    managers.registerSingleton("manager", manager);

    var cases = service.load(List.of(1L));

    assertThat(definition.get().getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_NESTED);
    assertThat(cases).hasSize(1);
    assertThat(dataOf(cases.get(0))).doesNotContainKey("aboutYouStatus");
  }
}
