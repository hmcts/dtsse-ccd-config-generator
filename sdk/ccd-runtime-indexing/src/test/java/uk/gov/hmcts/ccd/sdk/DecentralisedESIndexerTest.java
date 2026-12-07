package uk.gov.hmcts.ccd.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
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
