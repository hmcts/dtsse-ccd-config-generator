package uk.gov.hmcts.ccd.sdk.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.collect.ImmutableSet;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.JdbcTemplateAutoConfiguration;
import org.springframework.boot.autoconfigure.transaction.TransactionAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import uk.gov.hmcts.ccd.data.casedetails.SecurityClassification;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedCaseDetails;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedCaseEvent;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedEventDetails;
import uk.gov.hmcts.ccd.domain.model.definition.CaseDetails;
import uk.gov.hmcts.ccd.sdk.CaseReindexingService;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.api.HasRole;
import uk.gov.hmcts.ccd.sdk.config.DecentralisedFlywayAutoConfiguration;

@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(classes = IdempotentReplayIntegrationTest.TestConfig.class, properties = {
    "spring.datasource.url=jdbc:tc:postgresql:15-alpine:///ccd",
    "spring.datasource.driver-class-name=org.testcontainers.jdbc.ContainerDatabaseDriver"
})
class IdempotentReplayIntegrationTest {

  private static final long CASE_REFERENCE = 9999000000000000L;
  private static final long CASE_ID = 123L;
  private static final long CASE_ID_A = 456L;
  private static final long CASE_ID_B = 789L;
  private static final long CASE_REFERENCE_A = 1111000000000000L;
  private static final long CASE_REFERENCE_B = 2222000000000000L;
  private static final long UPSERT_CASE_REFERENCE = 3333000000000000L;
  private static final long REINDEX_CASE_REFERENCE = 4444000000000000L;
  private static final long LOWER_PRIORITY_REINDEX_CASE_REFERENCE = 5555000000000000L;
  private static final long LIVE_UPDATE_AFTER_REINDEX_CASE_REFERENCE = 6666000000000000L;
  private static final long CONFLICT_CASE_ID = 7777L;
  private static final long CONFLICT_CASE_REFERENCE = 7777000000007777L;
  private static final long CLIENT_CONTEXT_CASE_ID = 6060L;
  private static final long CLIENT_CONTEXT_CASE_REFERENCE = 6060000000006060L;
  private static final long STALE_NOOP_CASE_ID = 8888L;
  private static final long STALE_NOOP_CASE_REFERENCE = 8888000000008888L;

  @Autowired
  private NamedParameterJdbcTemplate jdbc;

  @Autowired
  private CaseDataRepository repository;

  @Autowired
  private ObjectMapper mapper;

  @Autowired
  private CaseReindexingService reindexingService;

  @Test
  void idempotentReplayReturnsEventVersionAndRevision() {
    seedCaseData(3, 5);
    long eventId = insertEvent(CASE_ID, "ev1", 1, 1, UUID.randomUUID());

    DecentralisedCaseDetails replayed = repository.caseDetailsAtEvent(CASE_REFERENCE, eventId);

    assertThat(replayed.getCaseDetails().getVersion()).isEqualTo(1);
    assertThat(replayed.getCaseDetails().getRevision()).isEqualTo(1L);

    DecentralisedCaseDetails latest = repository.getCase(CASE_REFERENCE);
    assertThat(latest.getCaseDetails().getVersion()).isEqualTo(3);
    assertThat(latest.getCaseDetails().getRevision()).isEqualTo(5L);
  }

  @Test
  void keepsAnEventsClientContextUntilTheEventIsDeleted() {
    seedCaseData(CLIENT_CONTEXT_CASE_ID, CLIENT_CONTEXT_CASE_REFERENCE, 1, 1);
    long eventId = insertEvent(CLIENT_CONTEXT_CASE_ID, "reply", 1, 1, UUID.randomUUID());

    assertThat(repository.clientContextAtEvent(eventId)).isEmpty();
    repository.saveClientContext(eventId, "first");
    repository.saveClientContext(eventId, "second");
    assertThat(repository.clientContextAtEvent(eventId)).contains("second");

    jdbc.update("delete from ccd.case_event where id = :id", Map.of("id", eventId));
    assertThat(repository.clientContextAtEvent(eventId)).isEmpty();
  }

  @Test
  void logsIncomingAndCommittedEventsWhenOptimisticUpdateConflicts(CapturedOutput output) {
    seedCaseData(CONFLICT_CASE_ID, CONFLICT_CASE_REFERENCE, 3, 3);
    insertEvent(CONFLICT_CASE_ID, "committed-event", 2, 2, UUID.randomUUID());
    insertEvent(CONFLICT_CASE_ID, "later-event", 3, 3, UUID.randomUUID());

    assertThatThrownBy(() ->
        repository.upsertCase(
            buildEvent(CONFLICT_CASE_REFERENCE, "TestCase"),
            Optional.of(mapper.createObjectNode().put("updated", true))
        ))
        .isInstanceOf(EmptyResultDataAccessException.class);

    assertThat(output)
        .contains("Rejecting event incoming-event for case " + CONFLICT_CASE_REFERENCE)
        .contains("submittedVersion=1")
        .contains("conflictingEvent=committed-event")
        .contains("conflictingEventRevision=2");
  }

  @Test
  void staleVersionIsAllowedWhenCaseDataAndMetadataAreUnchanged() {
    seedCaseData(STALE_NOOP_CASE_ID, STALE_NOOP_CASE_REFERENCE, 3, 3);

    long caseId = repository.upsertCase(
        buildEvent(STALE_NOOP_CASE_REFERENCE, "UnknownCaseType"),
        Optional.empty()
    );

    assertThat(caseId).isEqualTo(STALE_NOOP_CASE_ID);
    Map<String, Object> persisted = jdbc.queryForMap(
        """
            select version, case_revision, data::text as data
            from ccd.case_data
            where reference = :ref
            """,
        Map.of("ref", STALE_NOOP_CASE_REFERENCE)
    );
    assertThat(persisted.get("version")).isEqualTo(3);
    assertThat(persisted.get("case_revision")).isEqualTo(4L);
    assertThat(persisted.get("data")).isEqualTo("{}");
  }

  @Test
  void upsertReturnsTheRevisionItGaveTheCase() {
    seedCaseData(STALE_NOOP_CASE_ID + 100, STALE_NOOP_CASE_REFERENCE + 100, 3, 7);

    CaseDataRepository.Upserted upserted = repository.upsert(
        buildEvent(STALE_NOOP_CASE_REFERENCE + 100, "UnknownCaseType"), Optional.empty());

    assertThat(upserted.id()).isEqualTo(STALE_NOOP_CASE_ID + 100);
    assertThat(upserted.revision()).isEqualTo(8L);
    assertThat(jdbc.queryForObject("select case_revision from ccd.case_data where reference = :ref",
        Map.of("ref", STALE_NOOP_CASE_REFERENCE + 100), Long.class)).isEqualTo(8L);
  }

  @ParameterizedTest
  @EnumSource(MetadataChange.class)
  void staleVersionIsRejectedWhenMetadataWouldChange(MetadataChange change) {
    long caseId = STALE_NOOP_CASE_ID + 1 + change.ordinal();
    long caseReference = STALE_NOOP_CASE_REFERENCE + 1 + change.ordinal();
    seedCaseData(caseId, caseReference, 3, 3);
    var params = Map.of("ref", caseReference);
    if (change != MetadataChange.SUPPLEMENTARY_DATA) {
      jdbc.update(
          """
          update ccd.case_data
          set supplementary_data = '{"HMCTSServiceId":"ABA1"}'::jsonb
          where reference = :ref
          """,
          params
      );
    }

    var event = buildEvent(caseReference, "TestCase");
    switch (change) {
      case STATE -> event.getCaseDetails().setState("Closed");
      case TTL -> event.setResolvedTtl(LocalDate.of(2030, 1, 1));
      case SECURITY_CLASSIFICATION -> event.getCaseDetails().setSecurityClassification(SecurityClassification.PRIVATE);
      case SUPPLEMENTARY_DATA -> {
        // The configured HMCTSServiceId would be added to the stored empty object.
      }
      default -> throw new IllegalArgumentException("Unsupported metadata change: " + change);
    }

    String selectCase = "select * from ccd.case_data where reference = :ref";
    Map<String, Object> before = jdbc.queryForMap(selectCase, params);

    assertThatThrownBy(() -> repository.upsertCase(event, Optional.empty()))
        .isInstanceOf(EmptyResultDataAccessException.class);

    assertThat(jdbc.queryForMap(selectCase, params)).isEqualTo(before);
  }

  @Test
  void getCasesReturnsEmptyListWhenNoReferencesProvided() {
    assertThat(repository.getCases(List.of())).isEmpty();
  }

  @Test
  void getCasesReturnsStableOrderByReferenceAscending() {
    seedCaseData(CASE_ID_A, CASE_REFERENCE_A, 1, 1);
    seedCaseData(CASE_ID_B, CASE_REFERENCE_B, 1, 1);

    var cases = repository.getCases(java.util.List.of(CASE_REFERENCE_B, CASE_REFERENCE_A));

    assertThat(cases)
        .extracting(details -> details.getCaseDetails().getReference())
        .containsExactly(CASE_REFERENCE_A, CASE_REFERENCE_B);
  }

  @Test
  void upsertCaseEnforcesHmctsServiceIdInSupplementaryData() {
    repository.upsertCase(buildEvent(UPSERT_CASE_REFERENCE, "TestCase"), Optional.empty());

    String hmctsServiceId = jdbc.queryForObject(
        "select supplementary_data->>'HMCTSServiceId' from ccd.case_data where reference = :ref",
        Map.of("ref", UPSERT_CASE_REFERENCE),
        String.class
    );

    assertThat(hmctsServiceId).isEqualTo("ABA1");
  }

  @Test
  void upsertCaseLeavesSupplementaryDataEmptyWhenCaseTypeHasNoConfiguredServiceId() {
    long caseRef = UPSERT_CASE_REFERENCE + 1;
    repository.upsertCase(buildEvent(caseRef, "UnknownCaseType"), Optional.empty());

    String supplementaryData = jdbc.queryForObject(
        "select supplementary_data::text from ccd.case_data where reference = :ref",
        Map.of("ref", caseRef),
        String.class
    );

    assertThat(supplementaryData).isEqualTo("{}");
  }

  @Test
  void upsertCasePreservesUnrelatedSupplementaryDataKeys() {
    long caseRef = UPSERT_CASE_REFERENCE + 2;
    seedCaseData(caseRef, caseRef, 1, 1);

    jdbc.update(
        "update ccd.case_data set supplementary_data = :supplementary::jsonb where reference = :ref",
        Map.of(
            "supplementary", "{\"foo\":\"bar\",\"existingNumber\":42}",
            "ref", caseRef
        )
    );

    repository.upsertCase(buildEvent(caseRef, "TestCase"), Optional.empty());

    Map<String, Object> result = jdbc.queryForMap(
        """
            select supplementary_data->>'foo' as foo,
                   supplementary_data->>'existingNumber' as existing_number,
                   supplementary_data->>'HMCTSServiceId' as hmcts_service_id
            from ccd.case_data
            where reference = :ref
            """,
        Map.of("ref", caseRef)
    );

    assertThat(result.get("foo")).isEqualTo("bar");
    assertThat(result.get("existing_number")).isEqualTo("42");
    assertThat(result.get("hmcts_service_id")).isEqualTo("ABA1");
  }

  @Test
  void reindexingAdvancesExistingQueueRowToLatestRevision() {
    seedCaseData(REINDEX_CASE_REFERENCE, REINDEX_CASE_REFERENCE, 1, 5);
    jdbc.update(
        """
        update ccd.es_queue
           set case_revision = :stale_revision,
               enqueued_at = now() - interval '1 minute'
         where reference = :reference
        """,
        Map.of(
            "reference", REINDEX_CASE_REFERENCE,
            "stale_revision", 2
        )
    );

    reindexingService.enqueueCasesModifiedSince(LocalDate.now().minusDays(1));

    Long queuedRevision = jdbc.queryForObject(
        "select case_revision from ccd.es_queue where reference = :reference",
        Map.of("reference", REINDEX_CASE_REFERENCE),
        Long.class
    );
    assertThat(queuedRevision).isEqualTo(5L);

    Boolean keptLiveQueuePriority = jdbc.queryForObject(
        """
        select enqueued_at < now()
        from ccd.es_queue
        where reference = :reference
        """,
        Map.of("reference", REINDEX_CASE_REFERENCE),
        Boolean.class
    );
    assertThat(keptLiveQueuePriority).isTrue();
  }

  @Test
  void reindexingPlacesNewQueueRowsBehindLiveCaseUpdates() {
    seedCaseData(LOWER_PRIORITY_REINDEX_CASE_REFERENCE, LOWER_PRIORITY_REINDEX_CASE_REFERENCE, 1, 5);
    jdbc.update(
        "delete from ccd.es_queue where reference = :reference",
        Map.of("reference", LOWER_PRIORITY_REINDEX_CASE_REFERENCE)
    );

    reindexingService.enqueueCasesModifiedSince(LocalDate.now().minusDays(1));

    Boolean lowerPriorityByDefault = jdbc.queryForObject(
        """
        select enqueued_at >= now() + interval '5 hours'
        from ccd.es_queue
        where reference = :reference
        """,
        Map.of("reference", LOWER_PRIORITY_REINDEX_CASE_REFERENCE),
        Boolean.class
    );
    assertThat(lowerPriorityByDefault).isTrue();
  }

  @Test
  void liveCaseUpdateRestoresQueuePriorityAfterReindexingQueuedTheCase() {
    seedCaseData(LIVE_UPDATE_AFTER_REINDEX_CASE_REFERENCE, LIVE_UPDATE_AFTER_REINDEX_CASE_REFERENCE, 1, 5);
    jdbc.update(
        "delete from ccd.es_queue where reference = :reference",
        Map.of("reference", LIVE_UPDATE_AFTER_REINDEX_CASE_REFERENCE)
    );

    reindexingService.enqueueCasesModifiedSince(LocalDate.now().minusDays(1));

    Boolean lowerPriorityAfterReindex = jdbc.queryForObject(
        """
        select enqueued_at >= now() + interval '5 hours'
        from ccd.es_queue
        where reference = :reference
        """,
        Map.of("reference", LIVE_UPDATE_AFTER_REINDEX_CASE_REFERENCE),
        Boolean.class
    );
    assertThat(lowerPriorityAfterReindex).isTrue();

    jdbc.update(
        """
        update ccd.case_data
           set case_revision = :revision,
               last_modified = now()
         where reference = :reference
        """,
        Map.of(
            "reference", LIVE_UPDATE_AFTER_REINDEX_CASE_REFERENCE,
            "revision", 6
        )
    );

    Map<String, Object> queued = jdbc.queryForMap(
        """
        select case_revision,
               enqueued_at < now() + interval '1 minute' as live_priority
        from ccd.es_queue
        where reference = :reference
        """,
        Map.of("reference", LIVE_UPDATE_AFTER_REINDEX_CASE_REFERENCE)
    );
    assertThat(queued.get("case_revision")).isEqualTo(6L);
    assertThat(queued.get("live_priority")).isEqualTo(true);
  }

  private void seedCaseData(int version, long revision) {
    seedCaseData(CASE_ID, CASE_REFERENCE, version, revision);
  }

  private void seedCaseData(long caseId, long caseReference, int version, long revision) {
    var params = new MapSqlParameterSource()
        .addValue("id", caseId)
        .addValue("reference", caseReference)
        .addValue("version", version)
        .addValue("revision", revision);

    jdbc.update(
        """
        insert into ccd.case_data (
          id,
          reference,
          version,
          jurisdiction,
          case_type_id,
          state,
          data,
          supplementary_data,
          security_classification,
          case_revision,
          created_date,
          last_modified,
          last_state_modified_date
        ) values (
          :id,
          :reference,
          :version,
          'TEST',
          'TestCase',
          'Submitted',
          '{}'::jsonb,
          '{}'::jsonb,
          'PUBLIC',
          :revision,
          now(),
          now(),
          now()
        )
        """,
        params
    );
  }

  private DecentralisedCaseEvent buildEvent(long caseReference, String caseType) {
    var caseDetails = new CaseDetails();
    caseDetails.setReference(caseReference);
    caseDetails.setJurisdiction("TEST");
    caseDetails.setCaseTypeId(caseType);
    caseDetails.setState("Submitted");
    caseDetails.setVersion(1);
    caseDetails.setSecurityClassification(SecurityClassification.PUBLIC);

    return DecentralisedCaseEvent.builder()
        .caseDetails(caseDetails)
        .internalCaseId(caseReference)
        .eventDetails(DecentralisedEventDetails.builder()
            .caseType(caseType)
            .eventId("incoming-event")
            .build())
        .build();
  }

  private long insertEvent(
      long caseId,
      String eventId,
      int version,
      long revision,
      UUID idempotencyKey
  ) {
    var params = new MapSqlParameterSource()
        .addValue("case_data_id", caseId)
        .addValue("case_type_version", 1)
        .addValue("event_id", eventId)
        .addValue("summary", "summary")
        .addValue("description", "description")
        .addValue("user_id", "user-1")
        .addValue("case_type_id", "TestCase")
        .addValue("state_id", "Historical")
        .addValue("data", "{}")
        .addValue("user_first_name", "Test")
        .addValue("user_last_name", "User")
        .addValue("event_name", "Event One")
        .addValue("state_name", "Historical")
        .addValue("security_classification", "PUBLIC")
        .addValue("version", version)
        .addValue("case_revision", revision)
        .addValue("idempotency_key", idempotencyKey);

    return jdbc.queryForObject(
        """
        insert into ccd.case_event (
          case_data_id,
          case_type_version,
          event_id,
          summary,
          description,
          user_id,
          case_type_id,
          state_id,
          data,
          user_first_name,
          user_last_name,
          event_name,
          state_name,
          security_classification,
          version,
          case_revision,
          idempotency_key
        ) values (
          :case_data_id,
          :case_type_version,
          :event_id,
          :summary,
          :description,
          :user_id,
          :case_type_id,
          :state_id,
          :data::jsonb,
          :user_first_name,
          :user_last_name,
          :event_name,
          :state_name,
          :security_classification::ccd.securityclassification,
          :version,
          :case_revision,
          :idempotency_key
        )
        returning id
        """,
        params,
        Long.class
    );
  }

  @Configuration
  @Import({CaseDataRepository.class, CaseReindexingService.class})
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

    @Bean
    ResolvedConfigRegistry resolvedConfigRegistry() {
      var resolved = new ResolvedCCDConfig<>(
          Object.class,
          TestState.class,
          TestRole.class,
          Map.of(),
          ImmutableSet.copyOf(TestState.values())
      ) {
        @Override
        public String getCaseType() {
          return "TestCase";
        }

        @Override
        public String getHmctsServiceId() {
          return "ABA1";
        }
      };

      return new ResolvedConfigRegistry(List.of(resolved));
    }
  }

  private enum MetadataChange {
    STATE,
    TTL,
    SUPPLEMENTARY_DATA,
    SECURITY_CLASSIFICATION
  }

  private enum TestState {
    Submitted
  }

  private enum TestRole implements HasRole {
    CASEWORKER;

    @Override
    public String getRole() {
      return "caseworker";
    }

    @Override
    public String getCaseTypePermissions() {
      return "CRUD";
    }
  }
}
