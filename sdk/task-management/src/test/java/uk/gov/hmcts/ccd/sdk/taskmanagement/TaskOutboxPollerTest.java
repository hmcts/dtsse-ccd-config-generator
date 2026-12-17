package uk.gov.hmcts.ccd.sdk.taskmanagement;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import uk.gov.hmcts.ccd.sdk.taskmanagement.model.TaskAction;
import uk.gov.hmcts.ccd.sdk.taskmanagement.model.outbox.TaskOutboxRecord;
import uk.gov.hmcts.ccd.sdk.taskmanagement.search.GetTasksResponse;

class TaskOutboxPollerTest {

  private static final LocalDateTime CLAIMED_UNTIL = LocalDateTime.of(2026, 1, 1, 12, 5);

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
  void claimsAreStillHeld() {
    when(repository.renewClaim(any())).thenReturn(true);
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
        0,
        CLAIMED_UNTIL
    );
    when(repository.claimPending(5, 0)).thenReturn(List.of(record));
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
        0,
        CLAIMED_UNTIL
    );
    when(repository.claimPending(5, 0)).thenReturn(List.of(record));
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
        0,
        CLAIMED_UNTIL
    );
    when(repository.claimPending(5, 0)).thenReturn(List.of(record));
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
        0,
        CLAIMED_UNTIL
    );
    when(repository.claimPending(5, 0)).thenReturn(List.of(record));
    when(taskManagementApiClient.getTasks(eq("1234567890123456"), eq(List.of("registerNewCase"))))
        .thenReturn(ResponseEntity.ok().build());

    poller.poll();

    verify(repository).markProcessed(1L, 200);
    verifyNoMoreInteractionsAfterProcessing();
  }

  @Test
  void skipsARecordWhoseClaimAnotherPollerHasTakenOverAndSendsTheRest() {
    TaskOutboxRecord takenOver = initiateRecord(1L);
    TaskOutboxRecord stillHeld = initiateRecord(2L);
    when(repository.claimPending(5, 0)).thenReturn(List.of(takenOver, stillHeld));
    when(repository.renewClaim(takenOver)).thenReturn(false);
    when(taskManagementApiClient.createTask(any())).thenReturn(ResponseEntity.ok().build());

    poller.poll();

    verify(taskManagementApiClient).createTask(any());
    verify(repository, never()).markProcessed(eq(1L), anyInt());
    verify(repository, never()).markFailed(eq(1L), any(), any(), any());
    verify(repository).markProcessed(2L, 200);
  }

  @Test
  void sendsNothingWhenTheOnlyClaimHasBeenTakenOver() {
    TaskOutboxRecord takenOver = initiateRecord(1L);
    when(repository.claimPending(5, 0)).thenReturn(List.of(takenOver));
    when(repository.renewClaim(takenOver)).thenReturn(false);

    poller.poll();

    verifyNoInteractions(taskManagementApiClient);
    verify(repository).renewClaim(takenOver);
    verifyNoMoreInteractionsAfterClaim();
  }

  private TaskOutboxRecord initiateRecord(long id) {
    return new TaskOutboxRecord(
        id,
        """
            {
              "task": {
                "external_task_id": "task-%d",
                "case_id": "1234567890123456"
              }
            }
            """.formatted(id),
        TaskAction.INITIATE.getId(),
        0,
        CLAIMED_UNTIL
    );
  }

  private void verifyNoMoreInteractionsAfterProcessing() {
    verify(repository).renewClaim(any());
    verifyNoMoreInteractionsAfterClaim();
  }

  private void verifyNoMoreInteractionsAfterClaim() {
    verify(repository).claimPending(5, 0);
    verifyNoMoreInteractions(repository);
  }
}
