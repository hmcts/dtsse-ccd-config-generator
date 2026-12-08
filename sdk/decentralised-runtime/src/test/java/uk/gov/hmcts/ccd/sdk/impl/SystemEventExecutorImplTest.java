package uk.gov.hmcts.ccd.sdk.impl;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedCaseDetails;
import uk.gov.hmcts.ccd.domain.model.definition.CaseDetails;
import uk.gov.hmcts.ccd.sdk.ActorAttribution;
import uk.gov.hmcts.ccd.sdk.SystemEventAction;
import uk.gov.hmcts.ccd.sdk.SystemEventResult;

class SystemEventExecutorImplTest {

  private final CaseEventTransactionCoordinator coordinator = mock(CaseEventTransactionCoordinator.class);
  private final CaseDataRepository caseDataRepository = mock(CaseDataRepository.class);
  private SystemEventExecutorImpl executor;

  @BeforeEach
  void setUp() {
    executor = new SystemEventExecutorImpl(
        "system-id",
        "system-user",
        "Case",
        "System",
        coordinator,
        caseDataRepository
    );
  }

  @Test
  void rejectsNullIdempotencyKeyAndAction() {
    SystemEventAction action = context -> SystemEventResult.withoutStateTransition("evt", "Event");

    assertThatThrownBy(() -> executor.execute(1L, null, action))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("idempotency key");

    assertThatThrownBy(() -> executor.execute(1L, UUID.randomUUID(), null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("action is required");
  }

  @Test
  void rejectsNullActionResult() {
    DecentralisedCaseDetails details = new DecentralisedCaseDetails();
    CaseDetails caseDetails = new CaseDetails();
    caseDetails.setId("9");
    caseDetails.setCaseTypeId("CT");
    caseDetails.setState("Open");
    details.setCaseDetails(caseDetails);
    when(caseDataRepository.getCase(9L)).thenReturn(details);

    when(coordinator.execute(eq(9L), any(UUID.class), isNull(), any(Supplier.class)))
        .thenAnswer(inv -> {
          Supplier<?> prepare = inv.getArgument(3);
          prepare.get();
          return null;
        });

    SystemEventAction action = context -> null;
    assertThatThrownBy(() -> executor.execute(9L, UUID.randomUUID(), action))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("must return a result");
  }

  @Test
  void rejectsNullActorOnAttributedExecute() {
    assertThatThrownBy(() -> executor.execute(
        1L, (ActorAttribution) null, UUID.randomUUID(),
        context -> SystemEventResult.withoutStateTransition("evt", "Event")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Actor attribution is required");
  }
}
