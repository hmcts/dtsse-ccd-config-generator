package uk.gov.hmcts.ccd.sdk.taskmanagement.model.response;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import uk.gov.hmcts.ccd.sdk.taskmanagement.model.TaskPayload;

class TaskResponseModelsTest {

  @Test
  void constructsGetAndTerminationResponses() {
    TaskPayload task = TaskPayload.builder().id("t1").build();
    assertThat(new TaskGetResponse(List.of(task)).tasks()).containsExactly(task);
    assertThat(new TaskTerminationResponse(List.of(task)).tasks()).containsExactly(task);
  }
}
