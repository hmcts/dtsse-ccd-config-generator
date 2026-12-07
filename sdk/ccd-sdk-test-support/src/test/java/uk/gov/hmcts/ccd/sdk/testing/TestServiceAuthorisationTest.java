package uk.gov.hmcts.ccd.sdk.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uk.gov.hmcts.reform.authorisation.validators.AuthTokenValidator;

class TestServiceAuthorisationTest {

  private final TestServiceAuthorisation processor = new TestServiceAuthorisation();
  private AuthTokenValidator delegate;
  private AuthTokenValidator validator;

  @BeforeEach
  void setUp() {
    delegate = mock(AuthTokenValidator.class);
    validator = (AuthTokenValidator) processor.postProcessAfterInitialization(delegate, "validator");
  }

  @Test
  void testTokenShortCircuitsValidation() {
    validator.validate(TestServiceAuthorisation.TOKEN);
    validator.validate("ccd-sdk-test-s2s");
    validator.validate(TestServiceAuthorisation.TOKEN, List.of("caseworker"));

    verify(delegate, never()).validate(org.mockito.ArgumentMatchers.anyString());
    verify(delegate, never()).validate(
        org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyList());
  }

  @Test
  void nonTestTokenDelegatesValidation() {
    List<String> roles = List.of("caseworker");

    validator.validate("Bearer real-token");
    validator.validate("Bearer real-token", roles);

    verify(delegate).validate("Bearer real-token");
    verify(delegate).validate("Bearer real-token", roles);
  }

  @Test
  void getServiceNameReturnsCcdDataForTestToken() {
    assertThat(validator.getServiceName(TestServiceAuthorisation.TOKEN))
        .isEqualTo(TestServiceAuthorisation.SERVICE_NAME);
    assertThat(validator.getServiceName("ccd-sdk-test-s2s"))
        .isEqualTo(TestServiceAuthorisation.SERVICE_NAME);
  }

  @Test
  void getServiceNameDelegatesForOtherTokens() {
    when(delegate.getServiceName("other")).thenReturn("some_service");

    assertThat(validator.getServiceName("other")).isEqualTo("some_service");
    verify(delegate).getServiceName("other");
  }

  @Test
  void leavesNonValidatorBeansUntouched() {
    Object bean = new Object();

    assertThat(processor.postProcessAfterInitialization(bean, "other")).isSameAs(bean);
  }
}