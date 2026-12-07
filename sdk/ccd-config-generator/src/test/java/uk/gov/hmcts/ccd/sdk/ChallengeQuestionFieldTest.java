package uk.gov.hmcts.ccd.sdk;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.Test;
import uk.gov.hmcts.ccd.sdk.PropertyUtils;
import uk.gov.hmcts.ccd.sdk.api.ChallengeQuestion;
import uk.gov.hmcts.ccd.sdk.api.ChallengeQuestionField;
import uk.gov.hmcts.reform.fpl.enums.UserRole;
import uk.gov.hmcts.reform.fpl.model.CaseData;

public class ChallengeQuestionFieldTest {

  @Test
  public void questionBuilderSetsDisplayOrderAnswerFieldTypeAndAnswers() {
    ChallengeQuestion<CaseData, UserRole> challenge = new ChallengeQuestion<>("noc");
    ChallengeQuestion.ChallengeBuilder<CaseData, UserRole> parent =
        new ChallengeQuestion.ChallengeBuilder<>(challenge, CaseData.class, new PropertyUtils());

    ChallengeQuestionField.QuestionBuilder<CaseData, UserRole> question = parent
        .question("q1", "What is the case name?")
        .displayOrder(3)
        .answerFieldType("TextArea");

    question.answer(UserRole.LOCAL_AUTHORITY).field(CaseData::getCaseName);
    question.answer(UserRole.HMCTS_ADMIN).field("literalField");

    ChallengeQuestionField<UserRole> built = challenge.getQuestions().getFirst();
    assertThat(built.getDisplayOrder()).isEqualTo(3);
    assertThat(built.getAnswerFieldType()).isEqualTo("TextArea");
    assertThat(built.getAnswers()).hasSize(2);
    assertThat(built.getAnswers().getFirst().getPathSegments()).containsExactly("caseName");
    assertThat(built.getAnswers().get(1).getPathSegments()).containsExactly("literalField");
    assertThat(question.done()).isSameAs(parent);
  }
}
