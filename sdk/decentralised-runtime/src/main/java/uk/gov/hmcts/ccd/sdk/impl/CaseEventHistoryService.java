package uk.gov.hmcts.ccd.sdk.impl;

import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedAuditEvent;
import uk.gov.hmcts.ccd.sdk.CaseEventHistory;
import uk.gov.hmcts.ccd.sdk.CaseHistoryEvent;

@RequiredArgsConstructor
@Service(value = "uk.gov.hmcts.ccd.sdk.impl.CaseEventHistoryService")
class CaseEventHistoryService implements CaseEventHistory {

  private final AuditEventService auditEventService;

  @Override
  public List<CaseHistoryEvent> eventMetadata(long caseReference) {
    return auditEventService.loadHistory(caseReference).stream().map(CaseEventHistoryService::toEvent).toList();
  }

  @Override
  public List<CaseHistoryEvent> eventMetadata(long caseReference, Collection<String> eventIds) {
    Objects.requireNonNull(eventIds, "eventIds");
    if (eventIds.isEmpty()) {
      return List.of();
    }
    return auditEventService.loadHistory(caseReference, eventIds).stream()
        .map(CaseEventHistoryService::toEvent)
        .toList();
  }

  private static CaseHistoryEvent toEvent(DecentralisedAuditEvent recorded) {
    var event = recorded.getEvent();
    return new CaseHistoryEvent(
        recorded.getId(),
        event.getEventId(),
        event.getEventName(),
        event.getStateId(),
        event.getStateName(),
        event.getSummary(),
        event.getDescription(),
        // ccd.case_event.created_date holds UTC time
        event.getCreatedDate().toInstant(ZoneOffset.UTC),
        event.getUserId(),
        event.getUserFirstName(),
        event.getUserLastName(),
        event.getProxiedBy(),
        event.getProxiedByFirstName(),
        event.getProxiedByLastName()
    );
  }
}
