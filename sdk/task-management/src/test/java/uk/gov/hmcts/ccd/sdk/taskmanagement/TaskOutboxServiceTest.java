package uk.gov.hmcts.ccd.sdk.taskmanagement;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uk.gov.hmcts.ccd.sdk.taskmanagement.model.TaskPayload;
import uk.gov.hmcts.ccd.sdk.taskmanagement.model.outbox.ReconfigureTaskOutboxPayload;
import uk.gov.hmcts.ccd.sdk.taskmanagement.model.outbox.TerminateTaskOutboxPayload;
import uk.gov.hmcts.ccd.sdk.taskmanagement.model.request.TaskCreateRequest;

class TaskOutboxServiceTest {

  private TaskOutboxRepository repository;
  private TaskOutboxService service;

  @BeforeEach
  void setUp() {
    repository = mock(TaskOutboxRepository.class);
    service = new TaskOutboxService(repository, new ObjectMapper());
  }

  @Test
  void enqueuesCreateCompleteCancelAndReconfigure() {
    TaskPayload task = TaskPayload.builder()
        .externalTaskId("ext-1")
        .caseId("123")
        .caseTypeId("CASE")
        .build();
    service.enqueueTaskCreateRequest(new TaskCreateRequest(task));
    service.enqueueTaskCreateRequest(new TaskCreateRequest(task), LocalDateTime.now());
    service.enqueueTaskCompleteRequest(new TerminateTaskOutboxPayload("123", "CASE", List.of("type")));
    service.enqueueTaskCancelRequest(new TerminateTaskOutboxPayload("123", "CASE", List.of("type")));
    service.enqueueTaskReconfigureRequest(
        new ReconfigureTaskOutboxPayload("123", "CASE", List.of(task)));

    verify(repository).enqueue(eq("123"), anyString(), eq("initiate"), isNull());
    verify(repository).enqueue(eq("123"), anyString(), eq("initiate"), any(LocalDateTime.class));
    verify(repository).enqueue(eq("123"), anyString(), eq("complete"));
    verify(repository).enqueue(eq("123"), anyString(), eq("cancel"));
    verify(repository).enqueue(eq("123"), anyString(), eq("reconfigure"));
  }

  @Test
  void rejectsBlankAndEmptyInputs() {
    assertThatThrownBy(() -> service.enqueueTaskCreateRequest(null))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> service.enqueueTaskCreateRequest(new TaskCreateRequest(
        TaskPayload.builder().externalTaskId(" ").caseId("1").caseTypeId("C").build())))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.enqueueTaskCompleteRequest(
        new TerminateTaskOutboxPayload(" ", "CASE", List.of("t"))))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.enqueueTaskCancelRequest(
        new TerminateTaskOutboxPayload("1", "CASE", List.of())))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
