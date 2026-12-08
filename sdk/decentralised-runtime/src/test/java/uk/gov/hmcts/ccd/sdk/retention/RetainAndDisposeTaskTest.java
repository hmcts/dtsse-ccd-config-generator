package uk.gov.hmcts.ccd.sdk.retention;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionOperations;
import uk.gov.hmcts.ccd.sdk.RetainAndDisposePolicy;
import uk.gov.hmcts.ccd.sdk.impl.PostgresAdvisoryLock;
import uk.gov.hmcts.ccd.sdk.retention.RetainAndDisposeProperties.Mode;
import uk.gov.hmcts.ccd.sdk.retention.RetainAndDisposeRepository.CandidatePopulation;

class RetainAndDisposeTaskTest {

  private RetainAndDisposeProperties properties;
  private RetainAndDisposePolicy policy;
  private RetainAndDisposeRepository repository;
  private CoreCaseDataRetainAndDisposeClient ccdClient;
  private TransactionOperations transaction;
  private PostgresAdvisoryLock advisoryLock;
  private RetainAndDisposeTask task;

  @BeforeEach
  void setUp() {
    properties = mock(RetainAndDisposeProperties.class);
    policy = mock(RetainAndDisposePolicy.class);
    repository = mock(RetainAndDisposeRepository.class);
    ccdClient = mock(CoreCaseDataRetainAndDisposeClient.class);
    transaction = mock(TransactionOperations.class);
    advisoryLock = mock(PostgresAdvisoryLock.class);
    when(policy.caseTypes()).thenReturn(Set.of("CASE"));
    when(advisoryLock.runIfAcquired(anyString(), anyString(), any(Runnable.class))).thenAnswer(inv -> {
      inv.getArgument(2, Runnable.class).run();
      return true;
    });
    doAnswer(inv -> {
      Consumer<TransactionStatus> callback = inv.getArgument(0);
      callback.accept(mock(TransactionStatus.class));
      return null;
    }).when(transaction).executeWithoutResult(any());
    task = new RetainAndDisposeTask(properties, policy, repository, ccdClient, transaction, advisoryLock);
  }

  @Test
  void skipsWhenModeOff() {
    when(properties.getMode()).thenReturn(Mode.OFF);
    task.run();
    verify(advisoryLock, never()).runIfAcquired(anyString(), anyString(), any(Runnable.class));
  }

  @Test
  void dryRunMarksConfirmsAndDeletesWithoutCallingCcdMutations() {
    when(properties.getMode()).thenReturn(Mode.DRY_RUN);
    RetainAndDisposeCase candidate = new RetainAndDisposeCase(1L, "JUR", "CASE", "Open");
    when(repository.resolveCandidates(any(), anySet())).thenReturn(List.of(candidate));
    when(repository.findCandidatePopulations(anyList())).thenReturn(List.of());
    when(repository.findUnconfirmedPendingDisposalCases(anySet())).thenReturn(List.of(candidate));
    when(repository.findExpiredPendingDisposalCases(anySet())).thenReturn(List.of(candidate));
    when(ccdClient.isReadable(candidate)).thenReturn(true, false);

    task.run();

    verify(ccdClient, never()).markForDisposal(any());
    verify(ccdClient, never()).confirmDisposal(any());
    verify(policy, never()).dispose(anyLong());
  }

  @Test
  void liveModeTripsCircuitBreaker() {
    when(properties.getMode()).thenReturn(Mode.LIVE);
    RetainAndDisposeCase candidate = new RetainAndDisposeCase(2L, "JUR", "CASE", "Open");
    when(repository.resolveCandidates(any(), anySet())).thenReturn(List.of(candidate));
    when(repository.findCandidatePopulations(anyList())).thenReturn(List.of(
        new CandidatePopulation("CASE", "Open", 10, 10)
    ));
    when(properties.maximumCandidatePercentageFor("Open")).thenReturn(50);
    when(properties.getMinimumCandidateCount()).thenReturn(1);

    assertThatThrownBy(task::run).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("maximum percentage");
  }

  @Test
  void liveModeMarksDeletesAndSkipsWhenLockBusy() {
    when(properties.getMode()).thenReturn(Mode.LIVE);
    RetainAndDisposeCase candidate = new RetainAndDisposeCase(3L, "JUR", "CASE", "Open");
    when(repository.resolveCandidates(any(), anySet())).thenReturn(List.of(candidate));
    when(repository.findCandidatePopulations(anyList())).thenReturn(List.of());
    doThrow(new RuntimeException("ccd down")).when(ccdClient).markForDisposal(candidate);
    when(repository.findUnconfirmedPendingDisposalCases(anySet())).thenReturn(List.of(candidate));
    when(ccdClient.isReadable(candidate)).thenReturn(true, false);
    when(repository.findExpiredPendingDisposalCases(anySet())).thenReturn(List.of(candidate));

    task.run();
    verify(ccdClient).markForDisposal(candidate);
    verify(ccdClient).confirmDisposal(candidate);
    verify(policy).dispose(eq(3L));

    when(advisoryLock.runIfAcquired(anyString(), anyString(), any(Runnable.class))).thenReturn(false);
    task.run();
  }

  @Test
  void swallowsConfirmAndDeleteFailuresPerCase() {
    when(properties.getMode()).thenReturn(Mode.LIVE);
    RetainAndDisposeCase brokenConfirm = new RetainAndDisposeCase(4L, "JUR", "CASE", "PendingDisposal");
    RetainAndDisposeCase okConfirm = new RetainAndDisposeCase(5L, "JUR", "CASE", "PendingDisposal");
    RetainAndDisposeCase brokenDelete = new RetainAndDisposeCase(6L, "JUR", "CASE", "PendingDisposal");
    RetainAndDisposeCase okDelete = new RetainAndDisposeCase(7L, "JUR", "CASE", "PendingDisposal");
    when(repository.resolveCandidates(any(), anySet())).thenReturn(List.of());
    when(repository.findCandidatePopulations(anyList())).thenReturn(List.of());
    when(repository.findUnconfirmedPendingDisposalCases(anySet()))
        .thenReturn(List.of(brokenConfirm, okConfirm));
    when(ccdClient.isReadable(brokenConfirm)).thenReturn(true);
    when(ccdClient.isReadable(okConfirm)).thenReturn(true);
    doThrow(new RuntimeException("confirm failed")).when(ccdClient).confirmDisposal(brokenConfirm);
    when(repository.findExpiredPendingDisposalCases(anySet()))
        .thenReturn(List.of(brokenDelete, okDelete));
    when(ccdClient.isReadable(brokenDelete)).thenReturn(false);
    when(ccdClient.isReadable(okDelete)).thenReturn(false);
    doThrow(new RuntimeException("dispose failed")).when(policy).dispose(6L);

    task.run();

    verify(ccdClient).confirmDisposal(okConfirm);
    verify(policy).dispose(eq(7L));
  }

  @Test
  void dryRunLogsLocalDeletionWhenCcdNoLongerHasCase() {
    when(properties.getMode()).thenReturn(Mode.DRY_RUN);
    RetainAndDisposeCase missing = new RetainAndDisposeCase(8L, "JUR", "CASE", "PendingDisposal");
    when(repository.resolveCandidates(any(), anySet())).thenReturn(List.of());
    when(repository.findCandidatePopulations(anyList())).thenReturn(List.of());
    when(repository.findUnconfirmedPendingDisposalCases(anySet())).thenReturn(List.of());
    when(repository.findExpiredPendingDisposalCases(anySet())).thenReturn(List.of(missing));
    when(ccdClient.isReadable(missing)).thenReturn(false);

    task.run();

    verify(policy, never()).dispose(anyLong());
    verify(repository, never()).deletePendingDisposalCase(any());
  }

  @Test
  void liveModeRetainsLocalCaseStillPresentInCcd() {
    when(properties.getMode()).thenReturn(Mode.LIVE);
    RetainAndDisposeCase stillPresent = new RetainAndDisposeCase(9L, "JUR", "CASE", "PendingDisposal");
    when(repository.resolveCandidates(any(), anySet())).thenReturn(List.of());
    when(repository.findCandidatePopulations(anyList())).thenReturn(List.of());
    when(repository.findUnconfirmedPendingDisposalCases(anySet())).thenReturn(List.of());
    when(repository.findExpiredPendingDisposalCases(anySet())).thenReturn(List.of(stillPresent));
    when(ccdClient.isReadable(stillPresent)).thenReturn(true);

    task.run();

    verify(policy, never()).dispose(anyLong());
    verify(repository, never()).deletePendingDisposalCase(any());
    verify(transaction, never()).executeWithoutResult(any());
  }
}
