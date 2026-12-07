package uk.gov.hmcts.ccd.sdk.api.noc;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.Test;

public class NocAnswersResponseTest {

  @Test
  public void factoryMethodsCoverInvalidAndVerifiedShapes() {
    NocOrganisation organisation = new NocOrganisation("org-1", "Org");
    NocAnswersResponse verified = NocAnswersResponse.verified(organisation);
    assertThat(verified.isValid()).isTrue();
    assertThat(verified.organisation()).isEqualTo(organisation);
    assertThat(verified.statusMessage()).contains("verified");

    assertThat(NocAnswersResponse.answersEmpty().isValid()).isFalse();
    assertThat(NocAnswersResponse.answersMismatchQuestions(2, 1).message()).contains("2");
    assertThat(NocAnswersResponse.noAnswerProvidedForQuestion("q1").message()).contains("q1");
    assertThat(NocAnswersResponse.answersNotMatchedAnyLitigant().code()).isNotBlank();
    assertThat(NocAnswersResponse.answersNotIdentifyLitigant().status()).isEqualTo("BAD_REQUEST");
    assertThat(NocAnswersResponse.requestingOrgAlreadyRepresentsParty().errors()).isEmpty();
  }
}
