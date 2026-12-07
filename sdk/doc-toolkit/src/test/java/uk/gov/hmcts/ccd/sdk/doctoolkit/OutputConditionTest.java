package uk.gov.hmcts.ccd.sdk.doctoolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class OutputConditionTest {

  @Test
  void rejectsBlankIdentifier() {
    assertThatThrownBy(() -> new OutputCondition(" ", "info", "http://www.color.org"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("OutputCondition.identifier must be provided");
    assertThatThrownBy(() -> new OutputCondition(null, "info", "http://www.color.org"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("OutputCondition.identifier must be provided");
  }

  @Test
  void rejectsBlankRegistry() {
    assertThatThrownBy(() -> new OutputCondition("FOGRA39", "info", " "))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("OutputCondition.registryName must be provided");
    assertThatThrownBy(() -> new OutputCondition("FOGRA39", "info", null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("OutputCondition.registryName must be provided");
  }

  @Test
  void defaultsNullInfoToIdentifier() {
    OutputCondition condition = new OutputCondition("FOGRA51", null, "http://www.color.org");

    assertThat(condition.info()).isEqualTo("FOGRA51");
  }
}