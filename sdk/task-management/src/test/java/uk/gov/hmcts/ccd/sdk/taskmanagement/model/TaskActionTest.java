package uk.gov.hmcts.ccd.sdk.taskmanagement.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class TaskActionTest {

  @Test
  void fromIdMatchesCaseInsensitivelyAndRejectsUnknown() {
    assertThat(TaskAction.fromId("COMPLETE")).isEqualTo(TaskAction.COMPLETE);
    assertThat(TaskAction.fromId("cancel")).isEqualTo(TaskAction.CANCEL);
    assertThatThrownBy(() -> TaskAction.fromId("explode"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Unknown task action id");
  }
}
