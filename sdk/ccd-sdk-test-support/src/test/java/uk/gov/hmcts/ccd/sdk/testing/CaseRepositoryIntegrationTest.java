package uk.gov.hmcts.ccd.sdk.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import uk.gov.hmcts.ccd.sdk.CaseRepository;
import uk.gov.hmcts.ccd.sdk.CaseView;
import uk.gov.hmcts.ccd.sdk.CaseViewRequest;
import uk.gov.hmcts.ccd.sdk.api.CCDConfig;
import uk.gov.hmcts.ccd.sdk.api.DecentralisedConfigBuilder;
import uk.gov.hmcts.ccd.sdk.api.HasRole;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;

/**
 * Services inject {@link CaseRepository} by their own case and state types, with no bean of their own, and get the
 * case as their {@link CaseView} presents it.
 */
@CcdSdkTest(components = {
    CaseRepositoryIntegrationTest.AppealConfig.class,
    CaseRepositoryIntegrationTest.ClaimConfig.class,
    CaseRepositoryIntegrationTest.AppealView.class,
    CaseRepositoryIntegrationTest.ClaimView.class,
    CaseRepositoryIntegrationTest.Notes.class,
    CaseRepositoryIntegrationTest.ClaimReader.class,
    CaseRepositoryIntegrationTest.OwnRepository.class
})
class CaseRepositoryIntegrationTest {

  @Autowired
  private CcdEventTestSupport<Appeal, AppealState> appealEvents;

  @Autowired
  private CcdEventTestSupport<Claim, ClaimState> claimEvents;

  @Autowired
  private Notes notes;

  @Autowired
  private CaseRepository<Claim, ClaimState> claims;

  @Autowired
  private ClaimReader claimReader;

  @Autowired
  private CaseRepository<Claim, AppealState> wrongCaseType;

  @Autowired
  private CaseRepository<Appeal, ClaimState> wrongStateType;

  @Autowired
  private CaseRepository<Party, AppealState> bySupertype;

  @Autowired
  private JdbcTemplate jdbc;

  @Autowired
  private PlatformTransactionManager transactionManager;

  @Test
  void findsACaseAsItsViewPresentsIt() {
    long reference = appealEvents.seed(AppealState.Hearing, new Appeal("Joe Bloggs", null));

    var found = notes.appeals.find(reference).orElseThrow();

    assertThat(found.state()).isEqualTo(AppealState.Hearing);
    // The summary is added by the view, not stored.
    assertThat(found.data()).isEqualTo(appealEvents.view(reference))
        .isEqualTo(new Appeal("Joe Bloggs", "Joe Bloggs at Hearing"));

    var result = appealEvents.event(reference, "readOnly", found.data()).submitExpectingSuccess();

    assertThat(notes.appeals.find(reference).orElseThrow().revision())
        .isEqualTo(result.caseRevision())
        .isGreaterThan(found.revision());
  }

  @Test
  void eachCaseTypeIsPresentedByItsOwnView() {
    long reference = claimEvents.seed(ClaimState.Issued, new Claim("Jane Doe", null));

    var found = claims.find(reference).orElseThrow();

    assertThat(found.state()).isEqualTo(ClaimState.Issued);
    assertThat(found.data()).isEqualTo(new Claim("Jane Doe", true));
  }

  @Test
  void aRepositoryDeclaredInAGenericSuperclassGetsItsSubclassesTypes() {
    long reference = claimEvents.seed(ClaimState.Issued, new Claim("Jane Doe", null));

    assertThat(claimReader.cases.find(reference).orElseThrow().data()).isEqualTo(new Claim("Jane Doe", true));
  }

  @Test
  void findsNothingForAnUnknownCase() {
    assertThat(claims.find(1_000_000_000_000_000L)).isEmpty();
  }

  @Test
  void refusesACaseWhoseViewDoesNotProduceTheDeclaredTypes() {
    long appeal = appealEvents.seed(AppealState.Hearing, new Appeal("Joe Bloggs", null));

    assertThatThrownBy(() -> wrongCaseType.find(appeal))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining(Appeal.class.getName())
        .hasMessageContaining(Claim.class.getName());
    assertThatThrownBy(() -> wrongStateType.find(appeal))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining(AppealState.class.getName())
        .hasMessageContaining(ClaimState.class.getName());
    assertThatThrownBy(() -> claims.find(appeal)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void acceptsASupertypeOfTheViewsCaseType() {
    long reference = appealEvents.seed(AppealState.Hearing, new Appeal("Joe Bloggs", null));

    assertThat(bySupertype.find(reference).orElseThrow().data()).isInstanceOf(Appeal.class);
  }

  @Test
  void seesTheCallersUncommittedChanges() {
    long reference = appealEvents.seed(AppealState.Hearing, new Appeal("Joe Bloggs", null));

    new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
      jdbc.update("update ccd.case_data set state = 'Decided' where reference = ?", reference);

      assertThat(notes.appeals.find(reference).orElseThrow().state()).isEqualTo(AppealState.Decided);
      status.setRollbackOnly();
    });

    assertThat(notes.appeals.find(reference).orElseThrow().state()).isEqualTo(AppealState.Hearing);
  }

  interface Party {
  }

  record Appeal(String appellant, String summary) implements Party {
  }

  enum AppealState { Hearing, Decided }

  record Claim(String claimant, Boolean viewed) {
  }

  enum ClaimState { Issued }

  enum TestRole implements HasRole {
    User;

    @Override
    public String getRole() {
      return "caseworker";
    }

    @Override
    public String getCaseTypePermissions() {
      return "CRUD";
    }
  }

  /** A service component, injected by constructor as a service would, and used by a view and a config. */
  @Component
  static class Notes {
    final CaseRepository<Appeal, AppealState> appeals;

    Notes(CaseRepository<Appeal, AppealState> appeals) {
      this.appeals = appeals;
    }

    String summarise(Appeal appeal, AppealState state) {
      return appeal.appellant() + " at " + state;
    }
  }

  abstract static class Reader<C, S extends Enum<S>> {
    @Autowired
    CaseRepository<C, S> cases;
  }

  @Component
  static class ClaimReader extends Reader<Claim, ClaimState> {
  }

  /** A service's own bean, named as services often name theirs. */
  @Component("caseRepository")
  static class OwnRepository {
  }

  /** Depends on a bean holding a repository, so creating a repository must not need the configs. */
  @Component
  static class AppealConfig implements CCDConfig<Appeal, AppealState, TestRole> {
    AppealConfig(Notes notes) {
    }

    @Override
    public void configureDecentralised(DecentralisedConfigBuilder<Appeal, AppealState, TestRole> builder) {
      builder.caseType("Appeal", "Appeal", "Appeal");
      builder.jurisdiction("TEST", "Test", "Test");
      builder.decentralisedEvent("readOnly", payload -> SubmitResponse.defaultResponse()).forAllStates();
    }
  }

  @Component
  static class ClaimConfig implements CCDConfig<Claim, ClaimState, TestRole> {
    @Override
    public void configureDecentralised(DecentralisedConfigBuilder<Claim, ClaimState, TestRole> builder) {
      builder.caseType("Claim", "Claim", "Claim");
      builder.jurisdiction("TEST", "Test", "Test");
    }
  }

  /** Depends on a bean holding a repository, so creating a repository must not need the views. */
  @Component
  static class AppealView implements CaseView<Appeal, AppealState> {
    private final Notes notes;

    AppealView(Notes notes) {
      this.notes = notes;
    }

    @Override
    public Set<String> caseTypeIds() {
      return Set.of("Appeal");
    }

    @Override
    public Appeal getCase(CaseViewRequest<AppealState> request, Appeal blobCase) {
      return new Appeal(blobCase.appellant(), notes.summarise(blobCase, request.state()));
    }
  }

  @Component
  static class ClaimView implements CaseView<Claim, ClaimState> {
    @Override
    public Set<String> caseTypeIds() {
      return Set.of("Claim");
    }

    @Override
    public Claim getCase(CaseViewRequest<ClaimState> request, Claim blobCase) {
      return new Claim(blobCase.claimant(), true);
    }
  }
}
