package uk.gov.hmcts.ccd.sdk.taskmanagement;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import uk.gov.hmcts.ccd.sdk.taskmanagement.model.TaskAction;
import uk.gov.hmcts.ccd.sdk.taskmanagement.model.outbox.TaskOutboxRecord;
import uk.gov.hmcts.ccd.sdk.taskmanagement.search.GetTasksResponse;

class TaskOutboxPollerTest {

  private final TaskOutboxRepository repository = mock(TaskOutboxRepository.class);
  private final TaskManagementApiClient taskManagementApiClient = mock(TaskManagementApiClient.class);
  private final TaskOutboxRetryPolicy retryPolicy = new TaskOutboxRetryPolicy(new TaskManagementProperties());
  private final TaskOutboxPoller poller = new TaskOutboxPoller(
      repository,
      taskManagementApiClient,
      retryPolicy,
      5,
      new ObjectMapper()
  );

  @BeforeEach
  void setUp() {
    when(repository.markProcessing(1L)).thenReturn(true);
  }

  @Test
  void marksInitiateProcessedWhenTaskManagementReturnsSuccessfulEmptyResponse() {
    TaskOutboxRecord record = new TaskOutboxRecord(
        1L,
        """
            {
              "task": {
                "external_task_id": "task-1",
                "case_id": "1234567890123456"
              }
            }
            """,
        TaskAction.INITIATE.getId(),
        0
    );
    when(repository.findPending(5, 0)).thenReturn(List.of(record));
    when(taskManagementApiClient.createTask(any())).thenReturn(ResponseEntity.ok().build());

    poller.poll();

    verify(repository).markProcessed(1L, 200);
    verifyNoMoreInteractionsAfterProcessing();
  }

  @Test
  void marksReconfigureProcessedWhenTaskManagementReturnsSuccessfulEmptyResponse() {
    TaskOutboxRecord record = new TaskOutboxRecord(
        1L,
        """
            {
              "case_id": "1234567890123456",
              "case_type": "E2E",
              "tasks": []
            }
            """,
        TaskAction.RECONFIGURE.getId(),
        0
    );
    when(repository.findPending(5, 0)).thenReturn(List.of(record));
    when(taskManagementApiClient.reconfigureTask(any())).thenReturn(ResponseEntity.noContent().build());

    poller.poll();

    verify(repository).markProcessed(1L, 204);
    verifyNoMoreInteractionsAfterProcessing();
  }

  @Test
  void marksCompleteProcessedWhenNoTasksAreReturnedToTerminate() {
    TaskOutboxRecord record = new TaskOutboxRecord(
        1L,
        """
            {
              "case_id": "1234567890123456",
              "case_type": "E2E",
              "task_types": ["registerNewCase"]
            }
            """,
        TaskAction.COMPLETE.getId(),
        0
    );
    when(repository.findPending(5, 0)).thenReturn(List.of(record));
    when(taskManagementApiClient.getTasks(eq("1234567890123456"), eq(List.of("registerNewCase"))))
        .thenReturn(ResponseEntity.ok(GetTasksResponse.builder().tasks(List.of()).build()));

    poller.poll();

    verify(repository).markProcessed(1L, 200);
    verifyNoMoreInteractionsAfterProcessing();
  }

  @Test
  void marksCompleteProcessedWhenTaskSearchReturnsSuccessfulEmptyResponse() {
    TaskOutboxRecord record = new TaskOutboxRecord(
        1L,
        """
            {
              "case_id": "1234567890123456",
              "case_type": "E2E",
              "task_types": ["registerNewCase"]
            }
            """,
        TaskAction.COMPLETE.getId(),
        0
    );
    when(repository.findPending(5, 0)).thenReturn(List.of(record));
    when(taskManagementApiClient.getTasks(eq("1234567890123456"), eq(List.of("registerNewCase"))))
        .thenReturn(ResponseEntity.ok().build());

    poller.poll();

    verify(repository).markProcessed(1L, 200);
    verifyNoMoreInteractionsAfterProcessing();
  }

  @Test
  void skipsWhenMarkProcessingLosesTheRace() {
    TaskOutboxRecord record = new TaskOutboxRecord(1L, "{}", TaskAction.INITIATE.getId(), 0);
    when(repository.findPending(5, 0)).thenReturn(List.of(record));
    when(repository.markProcessing(1L)).thenReturn(false);

    poller.poll();

    verify(repository).findPending(5, 0);
    verify(repository).markProcessing(1L);
    verifyNoMoreInteractions(repository);
  }

  @Test
  void cancelsRetrievedTasksAndHandlesUnsuccessfulResponses() {
    TaskOutboxRecord record = new TaskOutboxRecord(
        1L,
        """
            {
              "case_id": "1234567890123456",
              "case_type": "E2E",
              "task_types": ["registerNewCase"]
            }
            """,
        TaskAction.CANCEL.getId(),
        0
    );
    when(repository.findPending(5, 0)).thenReturn(List.of(record));
    when(taskManagementApiClient.getTasks(eq("1234567890123456"), eq(List.of("registerNewCase"))))
        .thenReturn(ResponseEntity.ok(GetTasksResponse.builder()
            .tasks(List.of(uk.gov.hmcts.ccd.sdk.taskmanagement.model.TaskPayload.builder()
                .id("task-1").build()))
            .build()));
    when(taskManagementApiClient.terminateTask(any())).thenReturn(ResponseEntity.ok().build());

    poller.poll();

    verify(taskManagementApiClient).terminateTask(any());
    verify(repository).markProcessed(1L, 200);
  }

  @Test
  void recordsFailuresForBadPayloadsAndNonSuccessResponses() {
    TaskOutboxRecord badJson = new TaskOutboxRecord(1L, "{", TaskAction.INITIATE.getId(), 0);
    when(repository.findPending(5, 0)).thenReturn(List.of(badJson));

    poller.poll();

    verify(repository).markFailed(eq(1L), org.mockito.ArgumentMatchers.isNull(), any(), any());

    TaskOutboxRecord unsuccessful = new TaskOutboxRecord(
        2L,
        """
            {
              "task": {
                "external_task_id": "task-2",
                "case_id": "1234567890123456"
              }
            }
            """,
        TaskAction.INITIATE.getId(),
        0
    );
    when(repository.findPending(5, 0)).thenReturn(List.of(unsuccessful));
    when(repository.markProcessing(2L)).thenReturn(true);
    when(taskManagementApiClient.createTask(any())).thenReturn(ResponseEntity.status(500).build());

    poller.poll();

    verify(repository).markFailed(eq(2L), eq(500), any(), any());
  }

  @Test
  void treatsNullTerminateLookupAndNullCreateResponseAsFailures() {
    TaskOutboxRecord terminate = new TaskOutboxRecord(
        3L,
        """
            {
              "case_id": "1234567890123456",
              "case_type": "E2E",
              "task_types": ["registerNewCase"]
            }
            """,
        TaskAction.COMPLETE.getId(),
        0
    );
    when(repository.findPending(5, 0)).thenReturn(List.of(terminate));
    when(repository.markProcessing(3L)).thenReturn(true);
    when(taskManagementApiClient.getTasks(eq("1234567890123456"), eq(List.of("registerNewCase"))))
        .thenReturn(null);

    poller.poll();
    verify(repository).markFailed(eq(3L), org.mockito.ArgumentMatchers.isNull(), any(), any());

    TaskOutboxRecord create = new TaskOutboxRecord(
        4L,
        """
            {
              "task": {
                "external_task_id": "task-4",
                "case_id": "1234567890123456"
              }
            }
            """,
        TaskAction.INITIATE.getId(),
        0
    );
    when(repository.findPending(5, 0)).thenReturn(List.of(create));
    when(repository.markProcessing(4L)).thenReturn(true);
    when(taskManagementApiClient.createTask(any())).thenReturn(null);

    poller.poll();
    verify(repository).markFailed(eq(4L), org.mockito.ArgumentMatchers.isNull(), any(), any());
  }

  @Test
  void handlesFeignFailuresAndExhaustedRetriesAndNullReconfigureTasks() {
    TaskOutboxRecord feignFail = new TaskOutboxRecord(
        7L,
        """
            {
              "task": {
                "external_task_id": "task-7",
                "case_id": "1234567890123456"
              }
            }
            """,
        TaskAction.INITIATE.getId(),
        0
    );
    when(repository.findPending(5, 0)).thenReturn(List.of(feignFail));
    when(repository.markProcessing(7L)).thenReturn(true);
    doThrow(feignException(502, "bad gateway")).when(taskManagementApiClient).createTask(any());

    poller.poll();
    verify(repository).markFailed(eq(7L), eq(502), any(), any());

    TaskManagementProperties props = new TaskManagementProperties();
    props.getOutbox().getRetry().setMaxAttempts(1);
    TaskOutboxPoller exhausting = new TaskOutboxPoller(
        repository, taskManagementApiClient, new TaskOutboxRetryPolicy(props), 5, new ObjectMapper());
    TaskOutboxRecord exhausted = new TaskOutboxRecord(
        8L,
        """
            {
              "task": {
                "external_task_id": "task-8",
                "case_id": "1234567890123456"
              }
            }
            """,
        TaskAction.INITIATE.getId(),
        0
    );
    when(repository.findPending(5, 1)).thenReturn(List.of(exhausted));
    when(repository.markProcessing(8L)).thenReturn(true);
    doReturn(ResponseEntity.status(500).build()).when(taskManagementApiClient).createTask(any());
    exhausting.poll();
    verify(repository).markFailed(eq(8L), eq(500), any(), org.mockito.ArgumentMatchers.isNull());

    TaskOutboxRecord nullTasks = new TaskOutboxRecord(
        9L,
        """
            {
              "case_id": "1234567890123456",
              "case_type": "E2E",
              "tasks": null
            }
            """,
        TaskAction.RECONFIGURE.getId(),
        0
    );
    when(repository.findPending(5, 0)).thenReturn(List.of(nullTasks));
    when(repository.markProcessing(9L)).thenReturn(true);
    doReturn(ResponseEntity.ok().build()).when(taskManagementApiClient).reconfigureTask(any());
    poller.poll();
    verify(repository).markProcessed(9L, 200);
  }

  private static feign.FeignException feignException(int status, String body) {
    return feign.FeignException.errorStatus(
        "createTask",
        feign.Response.builder()
            .status(status)
            .reason(body)
            .request(feign.Request.create(
                feign.Request.HttpMethod.POST, "/tasks", java.util.Map.of(), null, feign.Util.UTF_8, null))
            .headers(java.util.Map.of())
            .body(body, feign.Util.UTF_8)
            .build()
    );
  }

  @Test
  void reconfigureMapsTaskFieldsAndHandlesRuntimeFailures() {
    TaskOutboxRecord reconfigure = new TaskOutboxRecord(
        5L,
        """
            {
              "case_id": "1234567890123456",
              "case_type": "E2E",
              "tasks": [
                {
                  "id": "task-5",
                  "task_title": "Title",
                  "case_category": "cat",
                  "case_name": "name",
                  "region": "1",
                  "location": "loc",
                  "work_type_id": "wt",
                  "role_category": "LEGAL",
                  "description": "desc",
                  "major_priority": 1,
                  "minor_priority": 2,
                  "location_name": "Court"
                }
              ]
            }
            """,
        TaskAction.RECONFIGURE.getId(),
        0
    );
    when(repository.findPending(5, 0)).thenReturn(List.of(reconfigure));
    when(repository.markProcessing(5L)).thenReturn(true);
    when(taskManagementApiClient.reconfigureTask(any())).thenReturn(ResponseEntity.ok().build());

    poller.poll();
    verify(repository).markProcessed(5L, 200);

    TaskOutboxRecord boom = new TaskOutboxRecord(
        6L,
        """
            {
              "task": {
                "external_task_id": "task-6",
                "case_id": "1234567890123456"
              }
            }
            """,
        TaskAction.INITIATE.getId(),
        0
    );
    when(repository.findPending(5, 0)).thenReturn(List.of(boom));
    when(repository.markProcessing(6L)).thenReturn(true);
    when(taskManagementApiClient.createTask(any())).thenThrow(new IllegalStateException("down"));

    poller.poll();
    verify(repository).markFailed(eq(6L), org.mockito.ArgumentMatchers.isNull(), any(), any());
  }

  private void verifyNoMoreInteractionsAfterProcessing() {
    verify(repository).findPending(5, 0);
    verify(repository).markProcessing(1L);
    verifyNoMoreInteractions(repository);
  }
}
