package uk.gov.hmcts.ccd.sdk.servicebus;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.jms.core.MessagePostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import uk.gov.hmcts.ccd.sdk.config.DecentralisedFlywayAutoConfiguration;

@SpringBootTest(classes = CcdCaseEventPublisherIntegrationTest.TestConfig.class, properties = {
    "spring.datasource.url=jdbc:tc:postgresql:15-alpine:///ccd",
    "spring.datasource.driver-class-name=org.testcontainers.jdbc.ContainerDatabaseDriver"
})
@Timeout(60)
class CcdCaseEventPublisherIntegrationTest {

  private static final long CASE_A = 1000000000000001L;
  private static final long CASE_B = 1000000000000002L;
  private static final long CASE_C = 1000000000000003L;

  @Autowired
  private JdbcTemplate jdbc;

  @Autowired
  private CcdMessageQueueRepository repository;

  @Autowired
  private PlatformTransactionManager transactionManager;

  @Autowired
  private DataSource dataSource;

  @BeforeEach
  void setUp() {
    jdbc.update("delete from ccd.case_data");
  }

  @Test
  void publishesAMessageAsSoonAsItIsCommittedWhenListening() throws Exception {
    seedCases(CASE_A, CASE_B);
    var broker = new RecordingJmsTemplate(any -> false);
    // Longer than the waits below, so only a notification can publish in time.
    var poller = poller(broker, Duration.ofMinutes(1), true);
    poller.start();
    try {
      awaitListening();
      // The first may be sent by the run on connecting; once it is published, only a notification can send the
      // second within the poll interval.
      long first = enqueue(CASE_A);
      awaitUntil(() -> publishedIds().contains(first));
      long second = enqueue(CASE_B);

      // A send is recorded before its row is marked published, so wait for the row.
      awaitUntil(() -> publishedIds().contains(second));
      assertThat(broker.sentIds()).containsExactly(first, second);
      assertThat(publishedIds()).containsExactlyInAnyOrder(first, second);
    } finally {
      poller.stop();
    }
  }

  @Test
  void defersPublishingForAPollIntervalAfterTheBrokerFails() throws Exception {
    seedCases(CASE_A, CASE_B);
    var firstSend = new AtomicBoolean(true);
    var broker = new RecordingJmsTemplate(id -> firstSend.getAndSet(false));
    var poller = poller(broker, Duration.ofSeconds(3), true);
    poller.start();
    try {
      awaitListening();
      long failed = enqueue(CASE_A);
      awaitUntil(() -> !broker.sentIds().isEmpty());
      assertThat(broker.sentIds()).containsExactly(failed);

      // Every send in that run failed, so this commit waits for the poll interval rather than publishing at once.
      long next = enqueue(CASE_B);
      Thread.sleep(1_000);
      assertThat(broker.sentIds()).containsExactly(failed);

      awaitUntil(() -> publishedIds().size() == 2);
      assertThat(publishedIds()).containsExactlyInAnyOrder(failed, next);
    } finally {
      poller.stop();
    }
  }

  @Test
  void treatsTheBrokerAsAvailableWhenOnlySomeCasesFail() {
    seedCases(CASE_A, CASE_B);
    long poisoned = enqueue(CASE_A);
    enqueue(CASE_B);

    // A message that always fails must not stop other cases being published on commit.
    assertThat(publisher(new RecordingJmsTemplate(id -> id == poisoned), 3).publishPendingCaseEvents())
        .isTrue();
    assertThat(publisher(new RecordingJmsTemplate(id -> true), 3).publishPendingCaseEvents()).isFalse();
  }

  @Test
  void publishesOnThePollWhenNotListening() throws Exception {
    seedCases(CASE_A);
    var broker = new RecordingJmsTemplate(any -> false);
    var poller = poller(broker, Duration.ofMillis(200), false);
    poller.start();
    try {
      long id = enqueue(CASE_A);
      awaitUntil(() -> publishedIds().contains(id));
      assertThat(broker.sentIds()).containsExactly(id);
    } finally {
      poller.stop();
    }
  }

  private CcdCaseEventPoller poller(JmsTemplate broker, Duration pollInterval, boolean listen) {
    var properties = properties(3);
    properties.setPollInterval(pollInterval);
    properties.setListenEnabled(listen);
    return new CcdCaseEventPoller(dataSource, publisher(broker, 3), properties);
  }

  private static void awaitUntil(BooleanSupplier condition) throws InterruptedException {
    long deadline = System.currentTimeMillis() + 10_000;
    while (!condition.getAsBoolean() && System.currentTimeMillis() < deadline) {
      Thread.sleep(20);
    }
  }

  private void awaitListening() throws InterruptedException {
    long deadline = System.currentTimeMillis() + 5_000;
    while (System.currentTimeMillis() < deadline) {
      Integer listeners = jdbc.queryForObject(
          "select count(*) from pg_stat_activity where state = 'idle' and query = 'LISTEN "
              + CcdCaseEventPoller.CHANNEL + "'", Integer.class);
      if (listeners != null && listeners > 0) {
        return;
      }
      Thread.sleep(20);
    }
    throw new AssertionError("Listener did not start listening");
  }

  @Test
  void skipsRemainingMessagesOfAFailedCaseWhileOtherCasesProgress() {
    seedCases(CASE_A, CASE_B, CASE_C);
    long a1 = enqueue(CASE_A);
    long a2 = enqueue(CASE_A);
    long a3 = enqueue(CASE_A);
    long b1 = enqueue(CASE_B);
    long b2 = enqueue(CASE_B);
    long c1 = enqueue(CASE_C);

    var broker = new RecordingJmsTemplate(id -> id == a1);
    // The first batch holds only case A, so it publishes nothing, yet cases B and C must still be published.
    publisher(broker, 3).publishPendingCaseEvents();

    assertThat(broker.sentIds()).containsExactlyInAnyOrder(a1, b1, b2, c1);
    assertThat(publishedIds()).containsExactlyInAnyOrder(b1, b2, c1);

    var retry = new RecordingJmsTemplate(id -> false);
    publisher(retry, 3).publishPendingCaseEvents();

    assertThat(retry.sentIds()).containsExactly(a1, a2, a3);
    assertThat(publishedIds()).containsExactlyInAnyOrder(a1, a2, a3, b1, b2, c1);
  }

  @Test
  void setsTheRoutingAndSessionPropertiesFromThePayload() {
    seedCases(CASE_A);
    long id = enqueue(CASE_A);
    jdbc.update("""
        update ccd.message_queue_candidates
           set message_information = message_information
               || jsonb_build_object('JurisdictionId', 'PCS', 'CaseTypeId', 'PCS_CASE', 'EventId', 'createClaim')
         where id = ?
        """, id);

    var broker = new RecordingJmsTemplate(any -> false);
    publisher(broker, 3).publishPendingCaseEvents();

    // Subscriptions filter on these, and JMSXGroupID is the session id that keeps a case's events in order.
    assertThat(broker.propertiesSent()).containsExactly(Map.of(
        "jurisdiction_id", "PCS",
        "case_type_id", "PCS_CASE",
        "case_id", String.valueOf(CASE_A),
        "JMSXGroupID", String.valueOf(CASE_A),
        "event_id", "createClaim"));
  }

  @Test
  void removesOnlyPublishedMessagesOlderThanTheRetentionPeriod() {
    seedCases(CASE_A);
    long old = enqueue(CASE_A);
    long recent = enqueue(CASE_A);
    jdbc.update("update ccd.message_queue_candidates set published = now() - interval '91 days' where id = ?", old);
    jdbc.update("update ccd.message_queue_candidates set published = now() - interval '89 days' where id = ?",
        recent);
    long pending = enqueue(CASE_A);

    publisher(new RecordingJmsTemplate(any -> false), 3).publishPendingCaseEvents();

    assertThat(jdbc.queryForList("select id from ccd.message_queue_candidates", Long.class))
        .containsExactlyInAnyOrder(recent, pending);
  }

  @Test
  void keepsPublishedMessagesWhenRetentionIsOff() {
    seedCases(CASE_A);
    long old = enqueue(CASE_A);
    jdbc.update("update ccd.message_queue_candidates set published = now() - interval '1000 days' where id = ?",
        old);

    var properties = properties(3);
    properties.setPublishedRetentionDays(0);
    new CcdCaseEventPublisher(repository, new RecordingJmsTemplate(any -> false), properties, transactionManager)
        .publishPendingCaseEvents();

    assertThat(jdbc.queryForList("select id from ccd.message_queue_candidates", Long.class)).containsExactly(old);
  }

  @Test
  void publishesACaseWithMoreMessagesThanABatchInOneRun() {
    seedCases(CASE_A);
    List<Long> ids = new ArrayList<>();
    for (int i = 0; i < 7; i++) {
      ids.add(enqueue(CASE_A));
    }

    var broker = new RecordingJmsTemplate(id -> false);
    publisher(broker, 3).publishPendingCaseEvents();

    assertThat(broker.sentIds()).containsExactlyElementsOf(ids);
    assertThat(unpublishedIds()).isEmpty();
  }

  @Test
  void poisonedCasesFillingBatchesDoNotStopOtherCasesBeingPublished() {
    List<Long> poisoned = List.of(3000000000000001L, 3000000000000002L, 3000000000000003L);
    List<Long> healthy = List.of(3000000000000004L, 3000000000000005L, 3000000000000006L);
    seedCases(poisoned.toArray(Long[]::new));
    seedCases(healthy.toArray(Long[]::new));
    Set<Long> poisonedIds = new HashSet<>();
    for (long reference : poisoned) {
      for (int i = 0; i < 4; i++) {
        poisonedIds.add(enqueue(reference));
      }
    }
    List<Long> healthyIds = healthy.stream().map(this::enqueue).toList();

    var broker = new RecordingJmsTemplate(poisonedIds::contains);
    // Each poisoned case fills a batch on its own, so three batches in a row publish nothing.
    publisher(broker, 4).publishPendingCaseEvents();

    assertThat(broker.sentIds()).filteredOn(poisonedIds::contains).hasSize(3);
    assertThat(publishedIds()).containsExactlyInAnyOrderElementsOf(healthyIds);
  }

  @Test
  void abortsRunWhenABatchWorthOfSendsInARowFail() {
    List<Long> cases = new ArrayList<>();
    for (long i = 0; i < 10; i++) {
      cases.add(4000000000000000L + i);
    }
    seedCases(cases.toArray(Long[]::new));
    cases.forEach(this::enqueue);

    var broker = new RecordingJmsTemplate(id -> true);
    publisher(broker, 3).publishPendingCaseEvents();

    // One batch of failed sends, rather than one attempt for every pending case.
    assertThat(broker.sentIds()).hasSize(3);
    assertThat(publishedIds()).isEmpty();
  }

  @Test
  void concurrentPublishersSendEachCaseInOrderWithoutOverlap() throws Exception {
    List<Long> cases = new ArrayList<>();
    for (long i = 0; i < 10; i++) {
      cases.add(2000000000000000L + i);
    }
    seedCases(cases.toArray(Long[]::new));

    var broker = new RecordingJmsTemplate(id -> false);
    var executor = Executors.newFixedThreadPool(5);
    try {
      Future<?> producer = executor.submit(() -> {
        for (int round = 0; round < 20; round++) {
          for (long reference : cases) {
            enqueue(reference);
          }
        }
      });
      List<Future<?>> publishers = new ArrayList<>();
      for (int i = 0; i < 4; i++) {
        var publisher = publisher(broker, 7);
        publishers.add(executor.submit(() -> {
          while (!producer.isDone() || !unpublishedIds().isEmpty()) {
            publisher.publishPendingCaseEvents();
          }
        }));
      }
      producer.get();
      for (Future<?> publisher : publishers) {
        publisher.get();
      }
    } finally {
      executor.shutdownNow();
    }

    assertThat(broker.overlappingSends).isEmpty();
    assertThat(broker.sentIds()).doesNotHaveDuplicates().hasSize(200);
    Map<Long, List<Long>> sentByCase = broker.sends.stream().collect(Collectors.groupingBy(
        Send::reference, Collectors.mapping(Send::id, Collectors.toList())));
    sentByCase.values().forEach(ids -> assertThat(ids).isSorted());
    assertThat(unpublishedIds()).isEmpty();
  }

  private CcdCaseEventPublisher publisher(JmsTemplate broker, int batchSize) {
    return new CcdCaseEventPublisher(repository, broker, properties(batchSize), transactionManager);
  }

  private static CcdServiceBusProperties properties(int batchSize) {
    var properties = new CcdServiceBusProperties();
    properties.setDestination("ccd-case-events-test");
    properties.setBatchSize(batchSize);
    return properties;
  }

  private void seedCases(Long... references) {
    for (long reference : references) {
      jdbc.update("""
          insert into ccd.case_data (id, reference, version, jurisdiction, case_type_id, state, data,
            supplementary_data, security_classification, case_revision, created_date, last_modified,
            last_state_modified_date)
          values (?, ?, 1, 'TEST', 'TestCase', 'Submitted', '{}'::jsonb, '{}'::jsonb, 'PUBLIC', 1,
            now(), now(), now())
          """, reference % 1_000_000_000L, reference);
    }
  }

  private long enqueue(long reference) {
    return new TransactionTemplate(transactionManager).execute(status -> {
      Long id = jdbc.queryForObject("""
          insert into ccd.message_queue_candidates (reference, message_type, message_information)
          values (?, 'CASE_EVENT', '{}'::jsonb)
          returning id
          """, Long.class, reference);
      jdbc.update("""
          update ccd.message_queue_candidates
             set message_information = jsonb_build_object('CaseId', reference::text, 'QueueId', id)
           where id = ?
          """, id);
      return id;
    });
  }

  private List<Long> publishedIds() {
    return jdbc.queryForList(
        "select id from ccd.message_queue_candidates where published is not null", Long.class);
  }

  private List<Long> unpublishedIds() {
    return jdbc.queryForList(
        "select id from ccd.message_queue_candidates where published is null", Long.class);
  }

  private record Send(long id, long reference) { }

  private static class RecordingJmsTemplate extends JmsTemplate {

    private final Predicate<Long> failing;
    private final List<Send> sends = Collections.synchronizedList(new ArrayList<>());
    private final Set<Long> inFlight = ConcurrentHashMap.newKeySet();
    private final Set<Long> overlappingSends = ConcurrentHashMap.newKeySet();
    private final List<Map<String, String>> propertiesSent = Collections.synchronizedList(new ArrayList<>());

    RecordingJmsTemplate(Predicate<Long> failing) {
      this.failing = failing;
    }

    @Override
    public void convertAndSend(String destination, Object message, MessagePostProcessor postProcessor) {
      JsonNode payload = (JsonNode) message;
      propertiesSent.add(stringPropertiesSetBy(postProcessor));
      send(payload.get("QueueId").asLong(), payload.get("CaseId").asLong());
    }

    List<Map<String, String>> propertiesSent() {
      return propertiesSent;
    }

    /** Runs the publisher's post-processor on a message that records the string properties it is given. */
    private static Map<String, String> stringPropertiesSetBy(MessagePostProcessor postProcessor) {
      Map<String, String> set = new LinkedHashMap<>();
      Message message = (Message) Proxy.newProxyInstance(Message.class.getClassLoader(),
          new Class<?>[] {Message.class}, (proxy, method, args) -> {
            if (method.getName().equals("setStringProperty")) {
              set.put((String) args[0], (String) args[1]);
              return null;
            }
            throw new UnsupportedOperationException(method.getName());
          });
      try {
        postProcessor.postProcessMessage(message);
      } catch (JMSException e) {
        throw new IllegalStateException(e);
      }
      return set;
    }

    List<Long> sentIds() {
      synchronized (sends) {
        return sends.stream().map(Send::id).toList();
      }
    }

    private void send(long id, long reference) {
      if (!inFlight.add(reference)) {
        overlappingSends.add(reference);
      }
      try {
        sends.add(new Send(id, reference));
        // Uneven latency lets publishers overtake each other, as they would with a real broker.
        Thread.sleep(ThreadLocalRandom.current().nextInt(4));
        if (failing.test(id)) {
          throw new IllegalStateException("Broker unavailable for message " + id);
        }
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException(e);
      } finally {
        inFlight.remove(reference);
      }
    }
  }

  @Configuration
  @Import(CcdMessageQueueRepository.class)
  @ImportAutoConfiguration({
      DecentralisedFlywayAutoConfiguration.class,
      DataSourceAutoConfiguration.class,
      JdbcTemplateAutoConfiguration.class,
      DataSourceTransactionManagerAutoConfiguration.class,
      TransactionAutoConfiguration.class,
      FlywayAutoConfiguration.class
  })
  static class TestConfig {

    @Bean
    ObjectMapper objectMapper() {
      return new ObjectMapper();
    }
  }
}
