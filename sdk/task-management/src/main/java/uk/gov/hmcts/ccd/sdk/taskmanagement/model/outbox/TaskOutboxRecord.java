package uk.gov.hmcts.ccd.sdk.taskmanagement.model.outbox;

import java.time.LocalDateTime;

/**
 * An outbox record claimed by a poller.
 *
 * @param claimedUntil the lease {@code claimPending} gave the record, as stored. The poller renews the claim only
 *     while the record still carries this lease; if another poller has since claimed the record, it does not.
 */
public record TaskOutboxRecord(
    long id,
    String payload,
    String requestedAction,
    int attemptCount,
    LocalDateTime claimedUntil
) {
}
