package uk.gov.hmcts.ccd.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.ErrorCause;
import co.elastic.clients.elasticsearch.core.BulkRequest;
import co.elastic.clients.elasticsearch.core.BulkResponse;
import co.elastic.clients.elasticsearch.core.bulk.BulkResponseItem;
import co.elastic.clients.elasticsearch.core.bulk.OperationType;
import co.elastic.clients.transport.endpoints.BooleanResponse;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(OutputCaptureExtension.class)
class DecentralisedESIndexerTest {
  private final DriverManagerDataSource dataSource = new DriverManagerDataSource();

  private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
      .withUserConfiguration(DecentralisedESIndexer.class)
      .withBean(DataSource.class, () -> dataSource)
      .withBean(JdbcTemplate.class, () -> new JdbcTemplate(dataSource))
      .withBean(TransactionTemplate.class, () ->
          new TransactionTemplate(new DataSourceTransactionManager(dataSource)));

  @Test
  void startsIndexerWhenIndexerConfigurationIsMissing() {
    contextRunner.run(context -> assertThat(context).hasSingleBean(DecentralisedESIndexer.class));
  }

  @Test
  void doesNotStartIndexerWhenDisabled() {
    contextRunner
        .withPropertyValues("ccd.sdk.decentralised.es-indexer.enabled=false")
        .run(context -> assertThat(context).doesNotHaveBean(DecentralisedESIndexer.class));
  }

  @Test
  void startsIndexerWhenExplicitlyEnabled() {
    contextRunner
        .withPropertyValues("ccd.sdk.decentralised.es-indexer.enabled=true")
        .run(context -> assertThat(context).hasSingleBean(DecentralisedESIndexer.class));
  }

  @Test
  void logsSuccessfulElasticsearchConnectionOnStartup(CapturedOutput output) throws Exception {
    HttpServer elasticsearch = startElasticsearchServer(200);
    DecentralisedESIndexer indexer = createIndexer(elasticsearch);

    try {
      indexer.start();

      assertThat(output).contains("Decentralised ES indexer successfully connected to Elasticsearch");
    } finally {
      indexer.destroy();
      elasticsearch.stop(0);
    }
  }

  @Test
  void logsWarningAndContinuesWhenElasticsearchConnectionFails(CapturedOutput output) throws Exception {
    HttpServer elasticsearch = startElasticsearchServer(500);
    DecentralisedESIndexer indexer = createIndexer(elasticsearch);

    try {
      indexer.start();

      assertThat(indexer.isRunning()).isTrue();
      assertThat(output)
          .contains("could not connect to Elasticsearch on startup; indexing will retry");
    } finally {
      indexer.destroy();
      elasticsearch.stop(0);
    }
  }

  @Test
  void logsWarningAndContinuesWhenElasticsearchIsUnreachable(CapturedOutput output) throws Exception {
    int unavailablePort = findUnavailablePort();
    DecentralisedESIndexer indexer = createIndexer("http://localhost:" + unavailablePort);

    try {
      indexer.start();

      assertThat(indexer.isRunning()).isTrue();
      assertThat(output)
          .contains("could not connect to Elasticsearch on startup; indexing will retry")
          .contains("ConnectException");
    } finally {
      indexer.destroy();
    }
  }

  @Test
  void parsesSingleHostWithScheme() {
    var hosts = DecentralisedESIndexer.parseElasticSearchHosts("https://es-master:9243");

    assertThat(hosts).hasSize(1);
    assertThat(hosts[0].toString()).isEqualTo("https://es-master:9243");
  }

  @Test
  void parsesSingleHostWithoutSchemeAsHttp() {
    var hosts = DecentralisedESIndexer.parseElasticSearchHosts("es-master:9200");

    assertThat(hosts).hasSize(1);
    assertThat(hosts[0].toString()).isEqualTo("http://es-master:9200");
  }

  @Test
  void parsesBareIpAsHttp() {
    var hosts = DecentralisedESIndexer.parseElasticSearchHosts("10.96.149.253");

    assertThat(hosts).hasSize(1);
    assertThat(hosts[0].toString()).isEqualTo("http://10.96.149.253");
  }

  @Test
  void parsesMultipleCommaSeparatedHosts() {
    var hosts = DecentralisedESIndexer.parseElasticSearchHosts(
        "http://es-one:9200,https://es-two:9243,es-three:9200");

    assertThat(hosts).extracting(Object::toString)
        .containsExactly(
            "http://es-one:9200",
            "https://es-two:9243",
            "http://es-three:9200");
  }

  @Test
  void parsesQuotedCommaSeparatedHosts() {
    var hosts = DecentralisedESIndexer.parseElasticSearchHosts(
        "\"http://ccd-data-0.service.core-compute-aat.internal:9200\","
            + "\"http://ccd-data-1.service.core-compute-aat.internal:9200\"");

    assertThat(hosts).extracting(Object::toString)
        .containsExactly(
            "http://ccd-data-0.service.core-compute-aat.internal:9200",
            "http://ccd-data-1.service.core-compute-aat.internal:9200");
  }

  @Test
  void trimsWhitespaceAroundHosts() {
    var hosts = DecentralisedESIndexer.parseElasticSearchHosts(" http://es-one:9200 , es-two:9200 ");

    assertThat(hosts).extracting(Object::toString)
        .containsExactly("http://es-one:9200", "http://es-two:9200");
  }

  @Test
  void rejectsEmptyCommaSeparatedEntry() {
    assertThatThrownBy(() -> DecentralisedESIndexer.parseElasticSearchHosts("http://es-one:9200, ,es-two:9200"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void treatsSuccessfulBulkActionsAsComplete() {
    assertThat(DecentralisedESIndexer.classifyBulkActionStatus(200))
        .isEqualTo(DecentralisedESIndexer.BulkActionOutcome.COMPLETE);
    assertThat(DecentralisedESIndexer.classifyBulkActionStatus(201))
        .isEqualTo(DecentralisedESIndexer.BulkActionOutcome.COMPLETE);
  }

  @Test
  void treatsVersionConflictAsComplete() {
    assertThat(DecentralisedESIndexer.classifyBulkActionStatus(409))
        .isEqualTo(DecentralisedESIndexer.BulkActionOutcome.COMPLETE);
  }

  @Test
  void treatsLogstashDlqDocumentStatusesAsDeadLetter() {
    assertThat(DecentralisedESIndexer.classifyBulkActionStatus(400))
        .isEqualTo(DecentralisedESIndexer.BulkActionOutcome.DEAD_LETTER);
    assertThat(DecentralisedESIndexer.classifyBulkActionStatus(404))
        .isEqualTo(DecentralisedESIndexer.BulkActionOutcome.DEAD_LETTER);
  }

  @Test
  void treatsOtherFailuresAsRetryable() {
    assertThat(DecentralisedESIndexer.classifyBulkActionStatus(413))
        .isEqualTo(DecentralisedESIndexer.BulkActionOutcome.RETRYABLE);
    assertThat(DecentralisedESIndexer.classifyBulkActionStatus(429))
        .isEqualTo(DecentralisedESIndexer.BulkActionOutcome.RETRYABLE);
    assertThat(DecentralisedESIndexer.classifyBulkActionStatus(500))
        .isEqualTo(DecentralisedESIndexer.BulkActionOutcome.RETRYABLE);
  }

  @Test
  void rejectsInvalidConstructorConfiguration() {
    assertThatThrownBy(() -> createIndexer("http://localhost:9200", 0, 100, 10_000, "1m"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("batch-size");
    assertThatThrownBy(() -> createIndexer("http://localhost:9200", 25, -1, 10_000, "1m"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("drain-delay-ms");
    assertThatThrownBy(() -> createIndexer("http://localhost:9200", 25, 100, 0, "1m"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("poll-interval-ms");
    assertThatThrownBy(() -> createIndexer("http://localhost:9200", 25, 100, 10_000, " "))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("bulk-timeout");
  }

  @Test
  void rejectsInvalidElasticsearchHostSyntax() {
    assertThatThrownBy(() -> DecentralisedESIndexer.parseElasticSearchHosts("http://[::1"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Invalid Elasticsearch host");
  }

  @Test
  void filterRetainsOnlyRequestedKeysAndIgnoresNullMaps() throws Exception {
    DecentralisedESIndexer indexer = createIndexer("http://localhost:9200");
    try {
      Map<String, Object> data = new HashMap<>();
      data.put("SearchCriteria", Map.of("a", 1));
      data.put("other", "drop-me");
      indexer.filter(data, "SearchCriteria");
      assertThat(data).containsOnlyKeys("SearchCriteria");
      indexer.filter(null, "SearchCriteria");
    } finally {
      indexer.destroy();
    }
  }

  @Test
  void startIsNoOpAfterTerminationAndStopInvokesCallback() throws Exception {
    HttpServer elasticsearch = startElasticsearchServer(200);
    DecentralisedESIndexer indexer = createIndexer(elasticsearch);
    try {
      AtomicBoolean called = new AtomicBoolean(false);
      indexer.stop(() -> called.set(true));
      assertThat(called).isTrue();
      assertThat(indexer.isRunning()).isFalse();

      indexer.start();
      assertThat(indexer.isRunning()).isFalse();
      indexer.runIndexer();
    } finally {
      indexer.destroy();
      elasticsearch.stop(0);
    }
  }

  @Test
  void listenAndPollUsesNotificationsAndUnlistensQuietly() throws Exception {
    HttpServer elasticsearch = startElasticsearchServer(200);
    DataSource ds = mock(DataSource.class);
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    PGConnection pgConnection = mock(PGConnection.class);
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
    when(ds.getConnection()).thenReturn(connection);
    when(connection.createStatement()).thenReturn(statement);
    when(connection.isClosed()).thenReturn(false);
    when(connection.unwrap(PGConnection.class)).thenReturn(pgConnection);
    when(pgConnection.getNotifications(anyInt())).thenAnswer(inv -> new PGNotification[] {mock(PGNotification.class)});

    DecentralisedESIndexer indexer = new DecentralisedESIndexer(
        ds, jdbc, transactionTemplate(),
        "http://localhost:" + elasticsearch.getAddress().getPort(),
        1_000, 1_000, 30, 25, 0, 20, "1m");
    try {
      indexer.start();
      Thread.sleep(80);
      doThrow(new SQLException("unlist")).when(statement).execute(contains("UNLISTEN"));
      indexer.stop();
      verify(statement, atLeastOnce()).execute(contains("LISTEN"));
    } finally {
      indexer.destroy();
      elasticsearch.stop(0);
    }
  }

  @Test
  void listenAndPollReconnectsWhenConnectionFails(CapturedOutput output) throws Exception {
    HttpServer elasticsearch = startElasticsearchServer(200);
    DataSource ds = mock(DataSource.class);
    when(ds.getConnection()).thenThrow(new SQLException("no db"));
    DecentralisedESIndexer indexer = new DecentralisedESIndexer(
        ds, mock(JdbcTemplate.class), transactionTemplate(),
        "http://localhost:" + elasticsearch.getAddress().getPort(),
        1_000, 1_000, 30, 25, 0, 20, "1m");
    try {
      indexer.start();
      Thread.sleep(1_200);
      assertThat(output.getOut() + output.getErr()).contains("notification listener failed; reconnecting");
    } finally {
      indexer.destroy();
      elasticsearch.stop(0);
    }
  }

  @Test
  void listenAndPollStopsQuietlyWhenTerminatedDuringReconnect() throws Exception {
    HttpServer elasticsearch = startElasticsearchServer(200);
    DataSource ds = mock(DataSource.class);
    AtomicInteger connections = new AtomicInteger();
    AtomicReference<DecentralisedESIndexer> indexerRef = new AtomicReference<>();
    when(ds.getConnection()).thenAnswer(invocation -> {
      if (connections.incrementAndGet() >= 2) {
        terminated(indexerRef.get()).set(true);
      }
      throw new SQLException("no db");
    });
    DecentralisedESIndexer indexer = new DecentralisedESIndexer(
        ds, mock(JdbcTemplate.class), transactionTemplate(),
        "http://localhost:" + elasticsearch.getAddress().getPort(),
        1_000, 1_000, 30, 25, 0, 20, "1m");
    indexerRef.set(indexer);
    try {
      indexer.start();
      Thread.sleep(1_400);
      assertThat(connections.get()).isGreaterThanOrEqualTo(2);
      assertThat(indexer.isRunning()).isFalse();
    } finally {
      indexer.destroy();
      elasticsearch.stop(0);
    }
  }


  @Test
  void unlistenQuietlyRunsWhenConnectionOpen() throws Exception {
    HttpServer elasticsearch = startElasticsearchServer(200);
    DataSource ds = mock(DataSource.class);
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    PGConnection pgConnection = mock(PGConnection.class);
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    stubEmptyClaim(jdbc);
    when(ds.getConnection()).thenReturn(connection);
    when(connection.createStatement()).thenReturn(statement);
    when(connection.isClosed()).thenReturn(false);
    when(connection.unwrap(PGConnection.class)).thenReturn(pgConnection);
    when(pgConnection.getNotifications(anyInt())).thenReturn(new PGNotification[0]);

    DecentralisedESIndexer indexer = new DecentralisedESIndexer(
        ds, jdbc, transactionTemplate(),
        "http://localhost:" + elasticsearch.getAddress().getPort(),
        1_000, 1_000, 30, 25, 0, 20, "1m");
    try {
      indexer.start();
      Thread.sleep(60);
      indexer.stop();
      verify(statement, atLeastOnce()).execute(contains("UNLISTEN"));
    } finally {
      indexer.destroy();
      elasticsearch.stop(0);
    }
  }

  @Test
  void unlistenSkipsWhenConnectionAlreadyClosed() throws Exception {
    HttpServer elasticsearch = startElasticsearchServer(200);
    DataSource ds = mock(DataSource.class);
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    PGConnection pgConnection = mock(PGConnection.class);
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
    when(ds.getConnection()).thenReturn(connection);
    when(connection.createStatement()).thenReturn(statement);
    when(connection.isClosed()).thenReturn(true);
    when(connection.unwrap(PGConnection.class)).thenReturn(pgConnection);
    when(pgConnection.getNotifications(anyInt())).thenReturn(null);

    DecentralisedESIndexer indexer = new DecentralisedESIndexer(
        ds, jdbc, transactionTemplate(),
        "http://localhost:" + elasticsearch.getAddress().getPort(),
        1_000, 1_000, 30, 25, 0, 20, "1m");
    try {
      indexer.start();
      Thread.sleep(60);
      indexer.stop();
      verify(statement, never()).execute(contains("UNLISTEN"));
    } finally {
      indexer.destroy();
      elasticsearch.stop(0);
    }
  }

  @Test
  void logsWarningWhenStartupPingReturnsFalse(CapturedOutput output) throws Exception {
    DecentralisedESIndexer indexer = createIndexer("http://localhost:9200");
    ElasticsearchClient client = mock(ElasticsearchClient.class);
    when(client.ping()).thenReturn(new BooleanResponse(false));
    setField(indexer, "client", client);
    try {
      indexer.start();
      assertThat(indexer.isRunning()).isTrue();
      assertThat(output).contains("could not connect to Elasticsearch on startup; indexing will retry");
    } finally {
      indexer.destroy();
    }
  }

  @Test
  void stopWarnsWhenWorkerDoesNotTerminate(CapturedOutput output) throws Exception {
    DecentralisedESIndexer indexer = createIndexer("http://localhost:9200", 25, 0, 50, "1m");
    ExecutorService executor = mock(ExecutorService.class);
    when(executor.awaitTermination(anyLong(), any(TimeUnit.class))).thenReturn(false);
    setField(indexer, "workerExecutor", executor);
    try {
      indexer.stop();
      verify(executor).shutdownNow();
      verify(executor).awaitTermination(anyLong(), any(TimeUnit.class));
      assertThat(output).contains("Decentralised ES indexer worker did not stop within");
    } finally {
      setField(indexer, "workerExecutor", Executors.newSingleThreadExecutor());
      indexer.destroy();
    }
  }

  @Test
  void stopPreservesInterruptWhenAwaitTerminationInterrupted() throws Exception {
    DecentralisedESIndexer indexer = createIndexer("http://localhost:9200", 25, 0, 50, "1m");
    ExecutorService executor = mock(ExecutorService.class);
    when(executor.awaitTermination(anyLong(), any(TimeUnit.class)))
        .thenThrow(new InterruptedException("stop"));
    setField(indexer, "workerExecutor", executor);
    try {
      indexer.stop();
      assertThat(Thread.currentThread().isInterrupted()).isTrue();
    } finally {
      Thread.interrupted();
      setField(indexer, "workerExecutor", Executors.newSingleThreadExecutor());
      indexer.destroy();
    }
  }

  @Test
  void indexesCaseAndCompletesQueueClaimWithoutGlobalSearch() throws Exception {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(
        queueRow(caseJson(false), 101L, 3L, 55L, "demo_cases", "9")));
    when(jdbc.batchUpdate(anyString(), anyList())).thenReturn(new int[] {1});

    ElasticsearchClient client = mock(ElasticsearchClient.class);
    stubBulk(client, bulkResponse(false,
        indexItem("9", "demo_cases", 201, null)));

    DecentralisedESIndexer indexer = createIndexer(
        "http://localhost:9200", jdbc, transactionTemplate(), 25, 0, 10_000, "1m");
    setField(indexer, "client", client);
    try {
      indexer.runIndexer();
      verify(client).bulk(any(Function.class));
      verify(jdbc, times(2)).batchUpdate(anyString(), anyList());
    } finally {
      indexer.destroy();
    }
  }

  @Test
  void indexesGlobalSearchProjectionAndDrainsFullBatches() throws Exception {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    AtomicInteger claims = new AtomicInteger();
    when(jdbc.queryForList(anyString(), any(Object[].class))).thenAnswer(invocation -> {
      if (claims.getAndIncrement() == 0) {
        return List.of(queueRow(caseJson(true), 202L, 4L, 66L, "demo_cases", "12"));
      }
      return List.of();
    });
    when(jdbc.batchUpdate(anyString(), anyList())).thenReturn(new int[] {1, 1});

    ElasticsearchClient client = mock(ElasticsearchClient.class);
    stubBulk(client, bulkResponse(false,
        indexItem("12", "demo_cases", 201, null),
        indexItem("12", "global_search", 201, null)));

    DecentralisedESIndexer indexer = createIndexer(
        "http://localhost:9200", jdbc, transactionTemplate(), 1, 0, 10_000, "1m");
    setField(indexer, "client", client);
    try {
      indexer.runIndexer();
      verify(client).bulk(any(Function.class));
      verify(jdbc, atLeast(2)).queryForList(anyString(), any(Object[].class));
      verify(jdbc, times(2)).batchUpdate(anyString(), anyList());
    } finally {
      indexer.destroy();
    }
  }

  @Test
  void completesStaleVersionConflictsAndWritesDeadLettersForRejectedDocs(CapturedOutput output)
      throws Exception {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(
        queueRow(caseJson(false), 303L, 5L, 77L, "demo_cases", "21"),
        queueRow(caseJson(false), 304L, 6L, 78L, "demo_cases", "22")));
    when(jdbc.batchUpdate(anyString(), anyList())).thenReturn(new int[] {1});

    ElasticsearchClient client = mock(ElasticsearchClient.class);
    stubBulk(client, bulkResponse(true,
        indexItem("21", "demo_cases", 409, ErrorCause.of(e -> e.type("version_conflict")
            .reason("version conflict, current version [9] is higher"))),
        indexItem("22", "demo_cases", 400, ErrorCause.of(e -> e.type("mapper_parsing_exception")
            .reason("failed to parse")))));

    DecentralisedESIndexer indexer = createIndexer(
        "http://localhost:9200", jdbc, transactionTemplate(), 25, 0, 10_000, "1m");
    setField(indexer, "client", client);
    try {
      indexer.runIndexer();
      assertThat(output.getOut() + output.getErr())
          .contains("Stale event processing skipped due to version conflict")
          .contains("elasticsearch indexing document rejected");
      verify(jdbc, times(3)).batchUpdate(anyString(), anyList());
    } finally {
      indexer.destroy();
    }
  }

  @Test
  void leavesClaimsLockedOnTransientBulkFailuresAndUsesErrorToStringFallback(CapturedOutput output)
      throws Exception {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(
        queueRow(caseJson(false), 404L, 7L, 88L, "demo_cases", "31")));
    when(jdbc.batchUpdate(anyString(), anyList())).thenReturn(new int[] {1});

    ErrorCause errorWithoutReason = mock(ErrorCause.class);
    when(errorWithoutReason.reason()).thenReturn(null);
    when(errorWithoutReason.toString()).thenReturn("ErrorCause[type=es_rejected]");

    ElasticsearchClient client = mock(ElasticsearchClient.class);
    stubBulk(client, bulkResponse(true,
        indexItem("31", "demo_cases", 429, errorWithoutReason)));

    DecentralisedESIndexer indexer = createIndexer(
        "http://localhost:9200", jdbc, transactionTemplate(), 1, 0, 10_000, "1m");
    setField(indexer, "client", client);
    try {
      indexer.runIndexer();
      assertThat(output.getOut() + output.getErr())
          .contains("elasticsearch indexing transient failure")
          .contains("ErrorCause[type=es_rejected]");
      verify(jdbc, never()).batchUpdate(anyString(), anyList());
      verify(jdbc, times(1)).queryForList(anyString(), any(Object[].class));
    } finally {
      indexer.destroy();
    }
  }

  @Test
  void handlesNullBulkErrorCauseAndLogsPollFailures(CapturedOutput output) throws Exception {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    when(jdbc.queryForList(anyString(), any(Object[].class)))
        .thenReturn(List.of(queueRow(caseJson(false), 505L, 8L, 99L, "demo_cases", "41")))
        .thenThrow(new RuntimeException("db down"));
    when(jdbc.batchUpdate(anyString(), anyList())).thenReturn(new int[] {1});

    ElasticsearchClient client = mock(ElasticsearchClient.class);
    stubBulk(client, bulkResponse(true,
        indexItem("41", "demo_cases", 500, null)));

    DecentralisedESIndexer indexer = createIndexer(
        "http://localhost:9200", jdbc, transactionTemplate(), 25, 0, 10_000, "1m");
    setField(indexer, "client", client);
    try {
      indexer.runIndexer();
      assertThat(output.getOut() + output.getErr())
          .contains("elasticsearch indexing transient failure");
      indexer.runIndexer();
      assertThat(output.getOut() + output.getErr())
          .contains("Decentralised ES indexer failed to poll for new cases");
    } finally {
      indexer.destroy();
    }
  }

  @Test
  void runIndexerSwallowsFailuresAfterTerminationWithoutErrorLog(CapturedOutput output)
      throws Exception {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    AtomicReference<DecentralisedESIndexer> indexerRef = new AtomicReference<>();
    when(jdbc.queryForList(anyString(), any(Object[].class))).thenAnswer(invocation -> {
      terminated(indexerRef.get()).set(true);
      throw new RuntimeException("shutdown race");
    });

    DecentralisedESIndexer indexer = createIndexer(
        "http://localhost:9200", jdbc, transactionTemplate(), 25, 0, 10_000, "1m");
    indexerRef.set(indexer);
    try {
      indexer.runIndexer();
      assertThat(output.getOut() + output.getErr())
          .doesNotContain("Decentralised ES indexer failed to poll for new cases");
      assertThat(terminated(indexer).get()).isTrue();
    } finally {
      indexer.destroy();
    }
  }

  @Test
  void runIndexerWrapsInvalidCaseJsonAsPollFailure(CapturedOutput output) throws Exception {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(
        queueRow("{not-json", 606L, 1L, 1L, "demo_cases", "51")));

    DecentralisedESIndexer indexer = createIndexer(
        "http://localhost:9200", jdbc, transactionTemplate(), 25, 0, 10_000, "1m");
    try {
      indexer.runIndexer();
      assertThat(output.getOut() + output.getErr())
          .contains("Decentralised ES indexer failed to poll for new cases");
    } finally {
      indexer.destroy();
    }
  }

  private static String caseJson(boolean withSearchCriteria) {
    if (!withSearchCriteria) {
      return "{\"data\":{\"plain\":\"value\"},\"supplementary_data\":{\"keep\":true},"
          + "\"last_modified\":\"2020-01-01\",\"created_date\":\"2019-01-01\"}";
    }
    return "{\"data\":{\"SearchCriteria\":{\"nested\":1},\"caseManagementLocation\":\"loc\","
        + "\"CaseAccessCategory\":\"cat\",\"caseNameHmctsInternal\":\"name\","
        + "\"caseManagementCategory\":\"mgmt\",\"dropMe\":true},"
        + "\"supplementary_data\":{\"HMCTSServiceId\":\"svc\",\"other\":2},"
        + "\"last_state_modified_date\":\"a\",\"last_modified\":\"b\",\"created_date\":\"c\"}";
  }

  private static BulkResponseItem indexItem(String id, String index, int status, ErrorCause error) {
    return BulkResponseItem.of(builder -> {
      builder.operationType(OperationType.Index)
          .id(id)
          .index(index)
          .status(status);
      if (error != null) {
        builder.error(error);
      }
      return builder;
    });
  }

  private static BulkResponse bulkResponse(boolean errors, BulkResponseItem... items) {
    return BulkResponse.of(builder -> builder.errors(errors).took(1L).items(List.of(items)));
  }


  @SuppressWarnings("unchecked")
  private static void stubBulk(ElasticsearchClient client, BulkResponse response) throws Exception {
    when(client.bulk(any(Function.class))).thenAnswer(invocation -> {
      Function<BulkRequest.Builder, Object> fn = invocation.getArgument(0);
      fn.apply(new BulkRequest.Builder());
      return response;
    });
  }

  private static void stubEmptyClaim(JdbcTemplate jdbc) {
    when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
  }

  private static void stubClaimRows(JdbcTemplate jdbc, List<Map<String, Object>> rows) {
    when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(rows);
  }

  private static AtomicBoolean terminated(DecentralisedESIndexer indexer) {
    return (AtomicBoolean) ReflectionTestUtils.getField(indexer, "terminated");
  }

  private static void setField(Object target, String name, Object value) throws Exception {
    var field = target.getClass().getDeclaredField(name);
    field.setAccessible(true);
    field.set(target, value);
  }

  private HttpServer startElasticsearchServer(int status) throws IOException {
    HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", exchange -> {
      exchange.getResponseHeaders().add("X-Elastic-Product", "Elasticsearch");
      exchange.sendResponseHeaders(status, -1);
      exchange.close();
    });
    server.start();
    return server;
  }

  private HttpServer startElasticsearchBulkServer(int pingStatus, AtomicReference<String> bulkBody)
      throws IOException {
    return startElasticsearchBulkServer(pingStatus, bulkBody, new AtomicInteger(), new AtomicReference<>(""));
  }

  private HttpServer startElasticsearchBulkServer(
      int pingStatus,
      AtomicReference<String> bulkBody,
      AtomicInteger bulkHits,
      AtomicReference<String> lastPath)
      throws IOException {
    HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", exchange -> {
      exchange.getResponseHeaders().add("X-Elastic-Product", "Elasticsearch");
      String path = exchange.getRequestURI().getPath();
      lastPath.set(exchange.getRequestMethod() + " " + path);
      exchange.getRequestBody().readAllBytes();
      if (path.contains("_bulk")) {
        bulkHits.incrementAndGet();
        byte[] body = bulkBody.get().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/vnd.elasticsearch+json;compatible-with=9");
        exchange.sendResponseHeaders(200, body.length);
        try (OutputStream os = exchange.getResponseBody()) {
          os.write(body);
        }
      } else {
        exchange.sendResponseHeaders(pingStatus, -1);
      }
      exchange.close();
    });
    server.start();
    return server;
  }

  private static String bulkSuccess(int items) {
    StringBuilder itemsJson = new StringBuilder();
    for (int i = 0; i < items; i++) {
      if (i > 0) {
        itemsJson.append(',');
      }
      itemsJson.append("{\"index\":{\"_id\":\"").append(i + 1).append("\",\"status\":201}}");
    }
    return "{\"errors\":false,\"items\":[" + itemsJson + "]}";
  }

  private static Map<String, Object> queueRow(
      String rowJson, long reference, long revision, long eventId, String indexId, String caseDataId) {
    Map<String, Object> row = new HashMap<>();
    row.put("row", rowJson);
    row.put("reference", reference);
    row.put("case_revision", revision);
    row.put("event_id", eventId);
    row.put("index_id", indexId);
    row.put("case_data_id", caseDataId);
    return row;
  }

  private TransactionTemplate transactionTemplate() {
    return new TransactionTemplate(mock(PlatformTransactionManager.class)) {
      @Override
      public <T> T execute(org.springframework.transaction.support.TransactionCallback<T> action) {
        return action.doInTransaction(mock(TransactionStatus.class));
      }

      @Override
      public void executeWithoutResult(java.util.function.Consumer<TransactionStatus> action) {
        action.accept(mock(TransactionStatus.class));
      }
    };
  }

  private DecentralisedESIndexer createIndexer(HttpServer elasticsearch) {
    return createIndexer("http://localhost:" + elasticsearch.getAddress().getPort());
  }

  private DecentralisedESIndexer createIndexer(String elasticsearchHost) {
    return createIndexer(elasticsearchHost, 25, 100, 10_000, "1m");
  }

  private DecentralisedESIndexer createIndexer(
      String elasticsearchHost,
      int batchSize,
      int drainDelayMs,
      int pollIntervalMs,
      String bulkTimeout) {
    return createIndexer(
        elasticsearchHost,
        new JdbcTemplate(dataSource),
        new TransactionTemplate(new DataSourceTransactionManager(dataSource)),
        batchSize,
        drainDelayMs,
        pollIntervalMs,
        bulkTimeout);
  }

  private DecentralisedESIndexer createIndexer(
      String elasticsearchHost,
      JdbcTemplate jdbcTemplate,
      TransactionTemplate transactionTemplate,
      int batchSize,
      int drainDelayMs,
      int pollIntervalMs,
      String bulkTimeout) {
    return new DecentralisedESIndexer(
        dataSource,
        jdbcTemplate,
        transactionTemplate,
        elasticsearchHost,
        1_000,
        1_000,
        30,
        batchSize,
        drainDelayMs,
        pollIntervalMs,
        bulkTimeout);
  }

  private int findUnavailablePort() throws IOException {
    try (ServerSocket socket = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
      return socket.getLocalPort();
    }
  }

}
