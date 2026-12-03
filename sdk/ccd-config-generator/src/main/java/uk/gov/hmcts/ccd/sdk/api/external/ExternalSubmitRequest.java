package uk.gov.hmcts.ccd.sdk.api.external;

import uk.gov.hmcts.ccd.sdk.api.AfterCommit;

/**
 * What an external event's submit handler is given: the case, the payload the frontend sent, who
 * sent it, and the state the case is in before the event. The state is one of the case type's state
 * enum, so it compares with {@code ==}; it is null when the case is in a state the enum no longer has.
 */
public record ExternalSubmitRequest<I>(long caseReference, I payload, ExternalUser user,
                                      AfterCommit afterCommitActions, Enum<?> state) {

  /** A submission with no state known. */
  public ExternalSubmitRequest(long caseReference, I payload, ExternalUser user, AfterCommit afterCommitActions) {
    this(caseReference, payload, user, afterCommitActions, null);
  }

  /** Runs the action once the event has committed, before its response is returned. */
  public void afterCommit(Runnable action) {
    afterCommitActions.add(action);
  }
}
