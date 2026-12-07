package uk.gov.hmcts.ccd.sdk.doctoolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import uk.gov.hmcts.ccd.sdk.doctoolkit.jobs.DocJobRepository;
import uk.gov.hmcts.ccd.sdk.doctoolkit.jobs.DocRequestJson;
import uk.gov.hmcts.ccd.sdk.type.Document;

/** Pure unit coverage for worker branches DocJobsTest does not hit. */
class DocJobWorkerUnitTest {

  private static final DocJob JOB = new DocJob(99L, "bundle", 1L);
  private static final DocJobWorker.Settings SETTINGS = new DocJobWorker.Settings(
      Duration.ofMillis(20), 1, Duration.ofMinutes(1), 2, Duration.ofMillis(1), Duration.ofMillis(10));

  private DocJobRepository repository;
  private DocToolkit toolkit;
  private DocJobHandler handler;
  private TransactionTemplate transactions;
  private DocJobWorker worker;

  @BeforeEach
  void setUp() {
    repository = mock(DocJobRepository.class);
    toolkit = mock(DocToolkit.class);
    handler = mock(DocJobHandler.class);
    transactions = mock(TransactionTemplate.class);
    when(repository.crashed(anyInt())).thenReturn(List.of());
    when(repository.claim(anyInt(), any(), anyInt())).thenReturn(List.of());
    worker = new DocJobWorker(repository, toolkit, handler, transactions, SETTINGS);
  }

  @AfterEach
  void tearDown() {
    worker.close();
  }

  @Test
  void startLogsPollingFailuresWithoutStopping() {
    when(repository.crashed(anyInt())).thenThrow(new IllegalStateException("db down"));
    worker.start();
    await().atMost(Duration.ofSeconds(2)).untilAsserted(() ->
        verify(repository, atLeastOnce()).crashed(anyInt()));
  }

  @Test
  void pollReturnsImmediatelyWhenAlreadyAtCapacity() throws Exception {
    CountDownLatch started = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    DocJobRepository.Claimed claimed = claimed(1, validRequestJson());
    when(repository.claim(eq(1), any(), anyInt())).thenReturn(List.of(claimed)).thenReturn(List.of());
    when(toolkit.renderAndStore(any(), anyLong())).thenAnswer(inv -> {
      started.countDown();
      release.await(5, TimeUnit.SECONDS);
      return stored();
    });
    stubSuccessfulComplete();

    worker.poll();
    assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
    worker.poll();
    verify(repository, atLeastOnce()).claim(eq(1), any(), anyInt());
    release.countDown();
    await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
        verify(transactions, atLeastOnce()).executeWithoutResult(any()));
  }

  @Test
  void unexpectedRenderFailureRetriesThenFailsOnFinalAttempt() throws Exception {
    DocJobRepository.Claimed first = claimed(1, validRequestJson());
    when(repository.claim(anyInt(), any(), anyInt())).thenReturn(List.of(first));
    when(toolkit.renderAndStore(any(), anyLong())).thenThrow(new IllegalStateException("boom"));
    when(repository.retryAt(any(), any())).thenReturn(true);

    worker.poll();
    await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
        verify(repository).retryAt(eq(first), any(Instant.class)));

    DocJobRepository.Claimed last = claimed(2, validRequestJson());
    when(repository.claim(anyInt(), any(), anyInt())).thenReturn(List.of(last));
    when(transactions.execute(any())).thenAnswer(inv -> {
      TransactionCallback<?> callback = inv.getArgument(0);
      when(repository.dequeue(last)).thenReturn(true);
      return callback.doInTransaction(mock(TransactionStatus.class));
    });

    worker.poll();
    await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
        verify(handler).failed(eq(JOB), any()));
  }

  @Test
  void completeGivesUpWhenTheLeaseWasLost() throws Exception {
    DocJobRepository.Claimed claimed = claimed(1, validRequestJson());
    when(repository.claim(anyInt(), any(), anyInt())).thenReturn(List.of(claimed));
    when(toolkit.renderAndStore(any(), anyLong())).thenReturn(stored());
    doAnswer(inv -> {
      Consumer<TransactionStatus> action = inv.getArgument(0);
      when(repository.dequeue(claimed)).thenReturn(false);
      action.accept(mock(TransactionStatus.class));
      return null;
    }).when(transactions).executeWithoutResult(any());

    worker.poll();
    await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
        verify(repository).release(claimed));
    verify(handler, never()).completed(any(), any());
  }

  @Test
  void completeRetriesWhenHandlerThrowsCheckedException() throws Exception {
    DocJobRepository.Claimed claimed = claimed(1, validRequestJson());
    when(repository.claim(anyInt(), any(), anyInt())).thenReturn(List.of(claimed));
    when(toolkit.renderAndStore(any(), anyLong())).thenReturn(stored());
    when(repository.retryAt(any(), any())).thenReturn(true);
    doAnswer(inv -> {
      Consumer<TransactionStatus> action = inv.getArgument(0);
      when(repository.dequeue(claimed)).thenReturn(true);
      doThrow(new Exception("handler db down")).when(handler).completed(any(), any());
      action.accept(mock(TransactionStatus.class));
      return null;
    }).when(transactions).executeWithoutResult(any());

    worker.poll();
    await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
        verify(repository).retryAt(eq(claimed), any()));
  }

  @Test
  void retryReleasesWhenTheJobIsNoLongerHeld() throws Exception {
    DocJobRepository.Claimed claimed = claimed(1, validRequestJson());
    when(repository.claim(anyInt(), any(), anyInt())).thenReturn(List.of(claimed));
    when(toolkit.renderAndStore(any(), anyLong()))
        .thenThrow(new DocToolkitException(DocToolkitException.Reason.IO_FAILURE, "tmp", true, null));
    when(repository.retryAt(any(), any())).thenReturn(false);

    worker.poll();
    await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
        verify(repository).release(claimed));
  }

  @Test
  void failReleasesWhenSupersededDuringGiveUp() {
    DocJobRepository.Claimed crashed = claimed(2, null);
    when(repository.crashed(anyInt())).thenReturn(List.of(crashed));
    when(transactions.execute(any())).thenAnswer(inv -> {
      TransactionCallback<Boolean> callback = inv.getArgument(0);
      when(repository.dequeue(crashed)).thenReturn(false);
      return callback.doInTransaction(mock(TransactionStatus.class));
    });

    worker.poll();
    verify(repository).release(crashed);
  }

  @Test
  void rejectedExecutionReleasesTheInFlightSlot() throws Exception {
    worker.close();
    DocJobWorker closed = new DocJobWorker(repository, toolkit, handler, transactions, SETTINGS);
    closed.close();
    DocJobRepository.Claimed claimed = claimed(1, validRequestJson());
    when(repository.claim(anyInt(), any(), anyInt())).thenReturn(List.of(claimed));

    closed.poll();

    // A second poll must still be able to claim: inFlight was decremented after rejection.
    CountDownLatch started = new CountDownLatch(1);
    DocJobWorker open = new DocJobWorker(repository, toolkit, handler, transactions, SETTINGS);
    when(toolkit.renderAndStore(any(), anyLong())).thenAnswer(inv -> {
      started.countDown();
      return stored();
    });
    stubSuccessfulComplete();
    when(repository.claim(anyInt(), any(), anyInt())).thenReturn(List.of(claimed));
    try {
      open.poll();
      assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
    } finally {
      open.close();
    }
  }

  @Test
  void settingsHelpersCopyFields() {
    DocJobWorker.Settings defaults = DocJobWorker.Settings.defaults();
    assertThat(defaults.withPollDelay(Duration.ofMillis(5)).pollDelay()).isEqualTo(Duration.ofMillis(5));
    assertThat(defaults.withMaxConcurrentRenders(4).maxConcurrentRenders()).isEqualTo(4);
  }

  @Test
  void startPollsSuccessfully() {
    when(repository.crashed(anyInt())).thenReturn(List.of());
    when(repository.claim(anyInt(), any(), anyInt())).thenReturn(List.of());
    worker.start();
    await().atMost(Duration.ofSeconds(2)).untilAsserted(() ->
        verify(repository, atLeastOnce()).claim(anyInt(), any(), anyInt()));
  }

  @Test
  void unreadableRequestGivesTheJobUp() {
    DocJobRepository.Claimed unreadable = claimed(1, "{not-json");
    when(repository.claim(anyInt(), any(), anyInt())).thenReturn(List.of(unreadable));
    when(transactions.execute(any())).thenAnswer(inv -> {
      TransactionCallback<?> callback = inv.getArgument(0);
      when(repository.dequeue(unreadable)).thenReturn(true);
      return callback.doInTransaction(mock(TransactionStatus.class));
    });

    worker.poll();
    await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
        verify(handler).failed(eq(JOB), any()));
  }

  @Test
  void unexpectedRuntimeFromRetryIsSwallowedByTheRenderThread() throws Exception {
    DocJobRepository.Claimed claimed = claimed(1, validRequestJson());
    when(repository.claim(anyInt(), any(), anyInt())).thenReturn(List.of(claimed));
    when(toolkit.renderAndStore(any(), anyLong()))
        .thenThrow(new DocToolkitException(DocToolkitException.Reason.IO_FAILURE, "tmp", true, null));
    when(repository.retryAt(any(), any())).thenThrow(new IllegalStateException("retry table down"));

    worker.poll();
    await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
        verify(repository).retryAt(eq(claimed), any()));
    // A follow-up poll must still be able to claim: inFlight was decremented after the swallow.
    when(repository.claim(anyInt(), any(), anyInt())).thenReturn(List.of());
    worker.poll();
    verify(repository, atLeastOnce()).claim(anyInt(), any(), anyInt());
  }

  @Test
  void finalAttemptGivesUpWhenAttachFails() throws Exception {
    DocJobRepository.Claimed claimed = claimed(2, validRequestJson());
    when(repository.claim(anyInt(), any(), anyInt())).thenReturn(List.of(claimed));
    when(toolkit.renderAndStore(any(), anyLong())).thenReturn(stored());
    doAnswer(inv -> {
      Consumer<TransactionStatus> action = inv.getArgument(0);
      when(repository.dequeue(claimed)).thenReturn(true);
      doThrow(new DocToolkitException(DocToolkitException.Reason.IO_FAILURE, "attach failed", true, null))
          .when(toolkit).attach(any(), anyLong());
      action.accept(mock(TransactionStatus.class));
      return null;
    }).when(transactions).executeWithoutResult(any());
    when(transactions.execute(any())).thenAnswer(inv -> {
      TransactionCallback<?> callback = inv.getArgument(0);
      when(repository.dequeue(claimed)).thenReturn(true);
      return callback.doInTransaction(mock(TransactionStatus.class));
    });

    worker.poll();
    await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
        verify(handler).failed(eq(JOB), any()));
  }

  private void stubSuccessfulComplete() {
    doAnswer(inv -> {
      Consumer<TransactionStatus> action = inv.getArgument(0);
      when(repository.dequeue(any())).thenReturn(true);
      action.accept(mock(TransactionStatus.class));
      return null;
    }).when(transactions).executeWithoutResult(any());
  }

  private static DocJobRepository.Claimed claimed(int attempts, String requestJson) {
    return new DocJobRepository.Claimed(JOB, UUID.randomUUID(), attempts, requestJson,
        UUID.randomUUID());
  }

  private static DocToolkit.Stored stored() {
    Document document = Document.builder().url("http://cdam/doc").filename("bundle.pdf").build();
    return new DocToolkit.Stored(new UploadedDoc(document, 1, List.of()), "hash");
  }

  private static String validRequestJson() {
    return DocRequestJson.write(PdfRequest.builder("Bundle")
        .document(DocSource.bytes(new byte[] {'%', 'P', 'D', 'F', '-'}, "a.pdf"))
        .build());
  }
}
