package uk.gov.hmcts.ccd.sdk.tasklist;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * What counts as no answer, shared by everything that reads a draft: a missing or null value, text that is blank,
 * and an empty list or object.
 */
public final class AnswerValues {

  private AnswerValues() {
  }

  public static boolean isEmpty(JsonNode value) {
    return value == null
        || value.isNull()
        || (value.isTextual() && value.asText().isBlank())
        || ((value.isArray() || value.isObject()) && value.isEmpty());
  }
}
