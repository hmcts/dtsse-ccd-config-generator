package uk.gov.hmcts.ccd.sdk;

import java.time.Instant;

/**
 * An event recorded against a case.
 *
 * @param id the event's id in the case's history
 * @param eventId the event's id in the case type definition
 * @param eventName the event's name
 * @param stateId the case's state after the event
 * @param stateName the name of that state
 * @param summary the event's summary
 * @param description the event's description, shown in History as its comment
 * @param createdAt when the event was recorded, reading the stored time as UTC as CCD's History does
 * @param userId the IDAM id of the user the event is attributed to
 * @param userFirstName that user's first name
 * @param userLastName that user's last name
 * @param proxiedBy the IDAM id of the user who acted on their behalf, if any
 * @param proxiedByFirstName that user's first name
 * @param proxiedByLastName that user's last name
 */
public record CaseHistoryEvent(
    long id,
    String eventId,
    String eventName,
    String stateId,
    String stateName,
    String summary,
    String description,
    Instant createdAt,
    String userId,
    String userFirstName,
    String userLastName,
    String proxiedBy,
    String proxiedByFirstName,
    String proxiedByLastName
) {
}
