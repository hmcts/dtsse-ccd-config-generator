package uk.gov.hmcts.ccd.sdk.tasklist;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.Test;

import static org.assertj.core.api.Assertions.assertThat;

public class AnswerValuesTest {

  private final ObjectMapper objectMapper = new ObjectMapper();

  @Test
  public void shouldTreatMissingNullBlankAndEmptyContainersAsEmpty() throws Exception {
    assertThat(AnswerValues.isEmpty(null)).isTrue();
    assertThat(AnswerValues.isEmpty(objectMapper.nullNode())).isTrue();
    assertThat(AnswerValues.isEmpty(json("\"\""))).isTrue();
    assertThat(AnswerValues.isEmpty(json("\"   \""))).isTrue();
    assertThat(AnswerValues.isEmpty(json("[]"))).isTrue();
    assertThat(AnswerValues.isEmpty(json("{}"))).isTrue();
  }

  @Test
  public void shouldTreatAnyOtherValueAsAnAnswer() throws Exception {
    assertThat(AnswerValues.isEmpty(json("\"text\""))).isFalse();
    assertThat(AnswerValues.isEmpty(json("0"))).isFalse();
    assertThat(AnswerValues.isEmpty(json("false"))).isFalse();
    assertThat(AnswerValues.isEmpty(json("[1]"))).isFalse();
  }

  @Test
  public void shouldAgreeWithTheAnswerCheckOnWhitespaceOnlyText() throws Exception {
    assertThat(EventPages.hasValue(json("\"  \""))).isEqualTo(!AnswerValues.isEmpty(json("\"  \"")));
  }

  private JsonNode json(String text) throws Exception {
    return objectMapper.readTree(text);
  }
}
