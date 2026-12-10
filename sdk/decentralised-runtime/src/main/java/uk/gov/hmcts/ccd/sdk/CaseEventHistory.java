package uk.gov.hmcts.ccd.sdk;

import java.util.Collection;
import java.util.List;

/**
 * Looks up the events recorded against a case.
 *
 * <p>Inject this rather than querying the {@code ccd} schema, whose tables are internal to the SDK.
 *
 * <p>This is a system-level API. Every event is returned with no access checks, unlike CCD's History, so a service
 * that shows these events to users is responsible for deciding which of them each user may see.
 *
 * <p>Only each event's metadata is read. The case data stored with each event is never loaded, so lookups stay
 * cheap however large the case's history is.
 */
public interface CaseEventHistory {

  /**
   * The case's events, most recent first.
   *
   * @param caseReference the case's 16 digit reference
   * @return the events, or none if the case does not exist
   */
  List<CaseHistoryEvent> eventMetadata(long caseReference);

  /**
   * The case's events of the given types, most recent first.
   *
   * @param caseReference the case's 16 digit reference
   * @param eventIds the events' ids in the case type definition, not null
   * @return the events, or none if the case does not exist, has no such events or no ids are given
   */
  List<CaseHistoryEvent> eventMetadata(long caseReference, Collection<String> eventIds);
}
