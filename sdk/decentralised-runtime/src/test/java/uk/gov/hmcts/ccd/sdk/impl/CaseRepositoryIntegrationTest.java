package uk.gov.hmcts.ccd.sdk.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import uk.gov.hmcts.ccd.sdk.CaseRepository;
import uk.gov.hmcts.ccd.sdk.CaseView;
import uk.gov.hmcts.ccd.sdk.CaseViewRequest;
import uk.gov.hmcts.ccd.sdk.CCDDefinitionGenerator;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.StoredCase;
import uk.gov.hmcts.ccd.sdk.api.CCDConfig;
import uk.gov.hmcts.ccd.sdk.api.ConfigBuilder;
import uk.gov.hmcts.ccd.sdk.api.HasRole;
import uk.gov.hmcts.ccd.sdk.config.CcdCaseDataMapperConfiguration;
import uk.gov.hmcts.ccd.sdk.config.DecentralisedFlywayAutoConfiguration;
import uk.gov.hmcts.ccd.sdk.config.DefinitionMapperConfiguration;
import uk.gov.hmcts.ccd.sdk.generator.JSONConfigGenerator;

/**
 * Services inject {@link CaseRepository} by their own case and state types, with no bean of their own, and get the
 * case as their {@link CaseView} presents it.
 */
@SpringBootTest(classes = CaseRepositoryIntegrationTest.TestConfig.class, properties = {
    "spring.datasource.url=jdbc:tc:postgresql:15-alpine:///ccd",
    "spring.datasource.driver-class-name=org.testcontainers.jdbc.ContainerDatabaseDriver"
})
class CaseRepositoryIntegrationTest {

  private static final long APPEAL_REFERENCE = 1_000_000_000_000_101L;
  private static final long CLAIM_REFERENCE = 1_000_000_000_000_102L;
  private static final long UNKNOWN_REFERENCE = 1_000_000_000_000_199L;

  @Autowired
  private Consumer consumer;

  @Autowired
  private CaseRepository<Appeal, AppealState> appeals;

  @Autowired
  private ObjectProvider<CaseRepository<Claim, ClaimState>> claimsProvider;

  @Autowired
  private CaseRepository<Claim, AppealState> wrongCaseType;

  @Autowired
  private CaseRepository<Appeal, ClaimState> wrongStateType;

  @Autowired
  private CaseRepository<Object, AppealState> anyCaseType;

  @Autowired
  private NamedParameterJdbcTemplate jdbc;

  @Autowired
  private PlatformTransactionManager transactionManager;

  @BeforeEach
  void setUp() {
    jdbc.getJdbcTemplate().execute("truncate table ccd.case_data cascade");
    insertCase(1, APPEAL_REFERENCE, "Appeal", "Hearing", "{\"appellant\": \"Joe Bloggs\"}", 3);
    insertCase(2, CLAIM_REFERENCE, "Claim", "Issued", "{\"claimant\": \"Jane Doe\"}", 5);
  }

  @Test
  void findsAStoredCaseAsItsViewPresentsIt() {
    StoredCase<Appeal, AppealState> found = consumer.appeals.find(APPEAL_REFERENCE).orElseThrow();

    assertThat(found.reference()).isEqualTo(APPEAL_REFERENCE);
    assertThat(found.caseTypeId()).isEqualTo("Appeal");
    assertThat(found.state()).isEqualTo(AppealState.Hearing);
    assertThat(found.revision()).isEqualTo(3);
    assertThat(found.data().appellant()).isEqualTo("Joe Bloggs");
    // Added by the view, not stored.
    assertThat(found.data().summary()).isEqualTo("Joe Bloggs at Hearing");
  }

  @Test
  void eachCaseTypeIsPresentedByItsOwnView() {
    StoredCase<Claim, ClaimState> claim = claimsProvider.getObject().find(CLAIM_REFERENCE).orElseThrow();

    assertThat(claim.caseTypeId()).isEqualTo("Claim");
    assertThat(claim.state()).isEqualTo(ClaimState.Issued);
    assertThat(claim.revision()).isEqualTo(5);
    assertThat(claim.data()).isEqualTo(new Claim("Jane Doe", true));
    assertThat(appeals.find(APPEAL_REFERENCE).orElseThrow().data().appellant()).isEqualTo("Joe Bloggs");
  }

  @Test
  void findsNothingForAnUnknownReference() {
    assertThat(appeals.find(UNKNOWN_REFERENCE)).isEmpty();
  }

  @Test
  void refusesACaseWhoseViewDoesNotProduceTheDeclaredTypes() {
    assertThatThrownBy(() -> wrongCaseType.find(APPEAL_REFERENCE))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Appeal")
        .hasMessageContaining(Appeal.class.getName())
        .hasMessageContaining(Claim.class.getName());
    assertThatThrownBy(() -> wrongStateType.find(APPEAL_REFERENCE))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining(AppealState.class.getName())
        .hasMessageContaining(ClaimState.class.getName());
    assertThatThrownBy(() -> appeals.find(CLAIM_REFERENCE))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Claim");
  }

  @Test
  void acceptsASupertypeOfTheViewsCaseType() {
    assertThat(anyCaseType.find(APPEAL_REFERENCE).orElseThrow().data()).isInstanceOf(Appeal.class);
  }

  @Test
  void seesTheCallersUncommittedChanges() {
    new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
      jdbc.update("""
          update ccd.case_data
             set data = '{"appellant": "Joe Changed"}'::jsonb, state = 'Decided'
           where reference = :reference
          """, Map.of("reference", APPEAL_REFERENCE));

      var found = appeals.find(APPEAL_REFERENCE).orElseThrow();
      assertThat(found.state()).isEqualTo(AppealState.Decided);
      assertThat(found.data().appellant()).isEqualTo("Joe Changed");
      status.setRollbackOnly();
    });

    assertThat(appeals.find(APPEAL_REFERENCE).orElseThrow().data().appellant()).isEqualTo("Joe Bloggs");
  }

  private void insertCase(long id, long reference, String caseType, String state, String data, long revision) {
    jdbc.update("""
        insert into ccd.case_data (id, reference, version, jurisdiction, case_type_id, state, data,
          supplementary_data, security_classification, case_revision, created_date, last_modified,
          last_state_modified_date)
        values (:id, :reference, 1, 'TEST', :caseType, :state, :data::jsonb, '{}'::jsonb, 'PUBLIC', :revision,
          now(), now(), now())
        """, Map.of("id", id, "reference", reference, "caseType", caseType, "state", state, "data", data,
        "revision", revision));
  }

  record Appeal(String appellant, String summary) {
  }

  enum AppealState { Hearing, Decided }

  record Claim(String claimant, Boolean viewed) {
  }

  enum ClaimState { Issued }

  enum TestRole implements HasRole {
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

  /** Used by a view, and holding a repository for its own background work. */
  @Component
  static class NoteService {
    final CaseRepository<Appeal, AppealState> appeals;

    NoteService(CaseRepository<Appeal, AppealState> appeals) {
      this.appeals = appeals;
    }

    String summarise(Appeal appeal, AppealState state) {
      return appeal.appellant() + " at " + state;
    }
  }

  /** Depends on a bean holding a repository, so creating a repository must not need the views. */
  static class AppealView implements CaseView<Appeal, AppealState> {
    private final NoteService notes;

    AppealView(NoteService notes) {
      this.notes = notes;
    }

    @Override
    public Appeal getCase(CaseViewRequest<AppealState> request, Appeal blobCase) {
      return new Appeal(blobCase.appellant(), notes.summarise(blobCase, request.state()));
    }
  }

  static class ClaimView implements CaseView<Claim, ClaimState> {
    @Override
    public Claim getCase(CaseViewRequest<ClaimState> request, Claim blobCase) {
      return new Claim(blobCase.claimant(), true);
    }
  }

  static class AppealConfig implements CCDConfig<Appeal, AppealState, TestRole> {
    @Override
    public void configure(ConfigBuilder<Appeal, AppealState, TestRole> builder) {
      builder.caseType("Appeal", "Appeal", "Appeal");
    }
  }

  static class ClaimConfig implements CCDConfig<Claim, ClaimState, TestRole> {
    @Override
    public void configure(ConfigBuilder<Claim, ClaimState, TestRole> builder) {
      builder.caseType("Claim", "Claim", "Claim");
    }
  }

  /** Injected by constructor, as a service would, and depended on by a case type's config. */
  @Component
  static class Consumer {
    final CaseRepository<Appeal, AppealState> appeals;

    Consumer(CaseRepository<Appeal, AppealState> appeals) {
      this.appeals = appeals;
    }
  }

  @Configuration
  @Import({
      CaseRepositoryConfiguration.class,
      CaseProjectionService.class,
      CaseDataRepository.class,
      DefinitionRegistry.class,
      ResolvedConfigRegistry.class,
      DefinitionMapperConfiguration.class,
      CcdCaseDataMapperConfiguration.class,
      CCDDefinitionGenerator.class,
      Consumer.class,
      NoteService.class
  })
  @ImportAutoConfiguration({
      DecentralisedFlywayAutoConfiguration.class,
      DataSourceAutoConfiguration.class,
      JdbcTemplateAutoConfiguration.class,
      DataSourceTransactionManagerAutoConfiguration.class,
      TransactionAutoConfiguration.class,
      FlywayAutoConfiguration.class
  })
  static class TestConfig {

    @Bean
    @Primary
    ObjectMapper objectMapper() {
      return new ObjectMapper();
    }

    /** A service's own repository, named as services often name theirs. */
    @Bean
    Object caseRepository() {
      return new Object();
    }

    @Bean
    AppealView appealView(NoteService notes) {
      return new AppealView(notes);
    }

    @Bean
    ClaimView claimView() {
      return new ClaimView();
    }

    /**
     * Depends on a bean holding a repository, as a config can on a service that reads cases. Building the views'
     * bindings when the repository is created would need the resolved configs while this is still being created.
     */
    @Bean
    AppealConfig appealConfig(Consumer consumer) {
      return new AppealConfig();
    }

    @Bean
    ClaimConfig claimConfig() {
      return new ClaimConfig();
    }

    @Bean
    @SuppressWarnings("rawtypes")
    JSONConfigGenerator jsonConfigGenerator() {
      return new JSONConfigGenerator<>(java.util.List.of());
    }
  }
}
