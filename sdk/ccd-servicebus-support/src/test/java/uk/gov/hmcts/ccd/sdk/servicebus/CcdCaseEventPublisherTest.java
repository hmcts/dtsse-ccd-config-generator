package uk.gov.hmcts.ccd.sdk.servicebus;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.jms.core.MessagePostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import uk.gov.hmcts.ccd.sdk.servicebus.CcdMessageQueueRepository.MessageQueueCandidate;

class CcdCaseEventPublisherTest {

  private final CcdMessageQueueRepository repository = mock(CcdMessageQueueRepository.class);
  private final JmsTemplate jmsTemplate = mock(JmsTemplate.class);
  private final ObjectMapper mapper = new ObjectMapper();
  private CcdServiceBusProperties properties;
  private CcdCaseEventPublisher publisher;

  @BeforeEach
  void setUp() {
    properties = new CcdServiceBusProperties();
    properties.setBatchSize(2);
    properties.setPublishedRetentionDays(7);
    properties.setDestination("ccd-case-events");
    publisher = new CcdCaseEventPublisher(repository, jmsTemplate, properties, stubTransactionManager());
  }

  @Test
  void skipsWhenDestinationMissing() {
    properties.setDestination(" ");
    publisher.publishPendingCaseEvents();
    verify(repository, never()).claimCases(anyString(), anyCollection(), anyInt());
  }

  @Test
  void publishesCandidatesAppliesJmsPropertiesAndCleansRetention() throws Exception {
    ObjectNode payload = mapper.createObjectNode()
        .put("JurisdictionId", "JUR")
        .put("CaseTypeId", "CASE")
        .put("CaseId", "1")
        .put("EventId", "create");
    MessageQueueCandidate candidate = new MessageQueueCandidate(
        10L, 1L, "CASE_EVENT", LocalDateTime.now(), payload);

    when(repository.claimCases(eq("CASE_EVENT"), anyCollection(), eq(2)))
        .thenReturn(List.of(1L))
        .thenReturn(List.of());
    when(repository.findOwnedUnpublishedMessages(eq("CASE_EVENT"), eq(List.of(1L)), eq(2)))
        .thenReturn(List.of(candidate));
    when(repository.deletePublishedBefore(eq("CASE_EVENT"), any(LocalDateTime.class))).thenReturn(3);

    doAnswer(inv -> {
      MessagePostProcessor post = inv.getArgument(2);
      jakarta.jms.Message message = mock(jakarta.jms.Message.class);
      post.postProcessMessage(message);
      verify(message).setStringProperty("jurisdiction_id", "JUR");
      verify(message).setStringProperty("case_type_id", "CASE");
      verify(message).setStringProperty("case_id", "1");
      verify(message).setStringProperty("JMSXGroupID", "1");
      verify(message).setStringProperty("event_id", "create");
      return null;
    }).when(jmsTemplate).convertAndSend(eq("ccd-case-events"), eq(payload), any(MessagePostProcessor.class));

    publisher.publishPendingCaseEvents();

    verify(repository).markPublished(eq(List.of(10L)), any(LocalDateTime.class));
    verify(repository).deletePublishedBefore(eq("CASE_EVENT"), any(LocalDateTime.class));
  }

  @Test
  void recordsFailedSendsAndAbortsWhenBrokerUnavailable() {
    ObjectNode payload = mapper.createObjectNode().put("CaseId", "9");
    MessageQueueCandidate first = new MessageQueueCandidate(
        1L, 9L, "CASE_EVENT", LocalDateTime.now(), payload);
    MessageQueueCandidate second = new MessageQueueCandidate(
        2L, 8L, "CASE_EVENT", LocalDateTime.now(), payload);

    when(repository.claimCases(eq("CASE_EVENT"), anyCollection(), eq(2)))
        .thenReturn(List.of(9L, 8L));
    when(repository.findOwnedUnpublishedMessages(eq("CASE_EVENT"), anyList(), eq(2)))
        .thenReturn(List.of(first, second));
    doThrow(new RuntimeException("broker down"))
        .when(jmsTemplate).convertAndSend(anyString(), any(), any(MessagePostProcessor.class));

    publisher.publishPendingCaseEvents();

    verify(repository, never()).markPublished(anyList(), any(LocalDateTime.class));
  }

  private static PlatformTransactionManager stubTransactionManager() {
    return new PlatformTransactionManager() {
      @Override
      public TransactionStatus getTransaction(TransactionDefinition definition) {
        return new SimpleTransactionStatus();
      }

      @Override
      public void commit(TransactionStatus status) {
      }

      @Override
      public void rollback(TransactionStatus status) {
      }
    };
  }
}
