package uk.gov.hmcts.ccd.sdk.testing;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import uk.gov.hmcts.ccd.sdk.CaseRepository;
import uk.gov.hmcts.ccd.sdk.CaseView;
import uk.gov.hmcts.ccd.sdk.CaseViewRequest;
import uk.gov.hmcts.ccd.sdk.api.CCDConfig;
import uk.gov.hmcts.ccd.sdk.api.DecentralisedConfigBuilder;
import uk.gov.hmcts.ccd.sdk.api.HasRole;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;

/** A focused test context provides {@link CaseRepository} to the service's own components, as the runtime does. */
@CcdSdkTest(components = {
    CaseRepositoryTestSupportIntegrationTest.BaseConfig.class,
    CaseRepositoryTestSupportIntegrationTest.ReadOnlyEvent.class,
    CaseRepositoryTestSupportIntegrationTest.TestView.class,
    CaseRepositoryTestSupportIntegrationTest.Notifications.class
})
class CaseRepositoryTestSupportIntegrationTest {

  @Autowired
  private CcdEventTestSupport<TestCase, TestState> events;

  @Autowired
  private Notifications notifications;

  @Test
  void aServiceComponentLoadsACaseAsItsViewPresentsIt() {
    long reference = events.seed(TestState.Open, new TestCase("stored"));

    var found = notifications.cases.find(reference).orElseThrow();

    assertThat(found.reference()).isEqualTo(reference);
    assertThat(found.caseTypeId()).isEqualTo("TestCase");
    assertThat(found.state()).isEqualTo(TestState.Open);
    assertThat(found.data()).isEqualTo(events.view(reference)).isEqualTo(new TestCase("stored (view)"));
  }

  @Test
  void seesTheRevisionEachEventGivesTheCase() {
    long reference = events.seed(TestState.Open, new TestCase("stored"));
    long before = notifications.cases.find(reference).orElseThrow().revision();

    var result = events.event(reference, "readOnly", new TestCase("submitted")).submitExpectingSuccess();

    assertThat(notifications.cases.find(reference).orElseThrow().revision())
        .isEqualTo(result.caseRevision())
        .isGreaterThan(before);
  }

  @Test
  void findsNothingForAnUnknownCase() {
    assertThat(notifications.cases.find(1_000_000_000_000_000L)).isEmpty();
  }

  record TestCase(String value) {
  }

  enum TestState {
    Open
  }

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

  /** A service component, injected as the service would declare it, with no bean of its own. */
  @Component
  static class Notifications {
    final CaseRepository<TestCase, TestState> cases;

    Notifications(CaseRepository<TestCase, TestState> cases) {
      this.cases = cases;
    }
  }

  @Component
  static class BaseConfig implements CCDConfig<TestCase, TestState, TestRole> {
    @Override
    public void configureDecentralised(DecentralisedConfigBuilder<TestCase, TestState, TestRole> builder) {
      builder.caseType("TestCase", "TestCase", "TestCase");
      builder.jurisdiction("TEST", "Test", "Test");
    }
  }

  @Component
  static class ReadOnlyEvent implements CCDConfig<TestCase, TestState, TestRole> {
    @Override
    public void configureDecentralised(DecentralisedConfigBuilder<TestCase, TestState, TestRole> builder) {
      builder.decentralisedEvent("readOnly", payload -> SubmitResponse.defaultResponse()).forAllStates();
    }
  }

  @Component
  static class TestView implements CaseView<TestCase, TestState> {
    @Override
    public Set<String> caseTypeIds() {
      return Set.of("TestCase");
    }

    @Override
    public TestCase getCase(CaseViewRequest<TestState> request, TestCase blobCase) {
      return new TestCase(blobCase.value() + " (view)");
    }
  }
}
