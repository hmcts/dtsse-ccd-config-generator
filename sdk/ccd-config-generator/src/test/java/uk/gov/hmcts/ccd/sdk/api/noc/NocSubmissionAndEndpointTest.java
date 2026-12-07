package uk.gov.hmcts.ccd.sdk.api.noc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.Test;

public class NocSubmissionAndEndpointTest {

  @Test
  public void submissionResponseFactories() {
    assertThat(NocSubmissionResponse.approved("role").isAccepted()).isTrue();
    assertThat(NocSubmissionResponse.pending("role").approvalStatus()).isEqualTo("PENDING");
    assertThat(NocSubmissionResponse.invalid(NocError.ANSWERS_EMPTY).isAccepted()).isFalse();
    assertThat(NocSubmissionResponse.invalid("code", "message").message()).isEqualTo("message");
  }

  @Test
  public void nocErrorFormatsAndHandlesEmptyArgs() {
    assertThat(NocError.ANSWERS_EMPTY.message()).contains("empty");
    assertThat(NocError.ANSWERS_EMPTY.message((Object[]) null)).contains("empty");
    assertThat(NocError.ANSWERS_MISMATCH_QUESTIONS.message(3, 1)).contains("3", "1");
  }

  @Test
  public void endpointBuilderRequiresHandlersAndNormalisesServices() {
    NocEndpoint endpoint = NocEndpoint.builder()
        .caseTypeId("CT")
        .authorisedServices(" XUI_WebApp ", "other")
        .validate((ctx, req) -> NocAnswersResponse.answersEmpty())
        .submit((ctx, req) -> NocSubmissionResponse.approved("role"))
        .build();

    assertThat(endpoint.caseTypeId()).isEqualTo("CT");
    assertThat(endpoint.isAuthorisedService("xui_webapp")).isTrue();
    assertThat(endpoint.isAuthorisedService(null)).isFalse();

    NocSubmitContext context = new NocSubmitContext("Bearer t", "u1", "a@b.c", "Name", "G", "F",
        null);
    assertThat(context.roles()).isEmpty();
    assertThat(endpoint.validate(context, new NocAnswersRequest(1L, List.of())).isValid())
        .isFalse();
    assertThat(endpoint.submit(context, new NocAnswersRequest(1L, List.of())).isAccepted())
        .isTrue();

    assertThatThrownBy(() -> NocEndpoint.builder().build())
        .isInstanceOf(NullPointerException.class);
  }
}
