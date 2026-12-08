package uk.gov.hmcts.ccd.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class CaseViewTest {

  private enum State {
    OPEN
  }

  private static final class DefaultView implements CaseView<String, State> {
  }

  @Test
  void defaultGetCaseThrowsUnsupportedOperation() {
    CaseView<String, State> view = new DefaultView();
    CaseViewRequest<State> request = new CaseViewRequest<>(1L, State.OPEN);

    assertThat(view.caseTypeIds()).isEmpty();
    assertThatThrownBy(() -> view.getCase(request))
        .isInstanceOf(UnsupportedOperationException.class)
        .hasMessageContaining("must override getCase");
  }

  @Test
  void defaultBlobOverloadDelegatesToRequestOnlyGetCase() {
    CaseView<String, State> view = new DefaultView();
    CaseViewRequest<State> request = new CaseViewRequest<>(2L, State.OPEN);

    assertThatThrownBy(() -> view.getCase(request, "blob"))
        .isInstanceOf(UnsupportedOperationException.class)
        .hasMessageContaining("must override getCase");
  }
}
