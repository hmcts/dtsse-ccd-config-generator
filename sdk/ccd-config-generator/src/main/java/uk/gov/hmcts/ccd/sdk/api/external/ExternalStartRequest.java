package uk.gov.hmcts.ccd.sdk.api.external;

import java.util.Objects;

/**
 * What an external event's start handler is given when a frontend starts the event: the case it
 * is starting on, who is starting it, anything the frontend said about it in its client context,
 * such as which record the user chose, and the state the case is in. The handler loads whatever it
 * needs to send the frontend. The state is one of the case type's state enum, so it compares with
 * {@code ==}; it is null when the case is in a state the enum no longer has.
 */
public record ExternalStartRequest(long caseReference, ExternalUser user, ClientContext clientContext,
                                   Enum<?> state) {

  public ExternalStartRequest {
    clientContext = Objects.requireNonNullElse(clientContext, ClientContext.none());
  }

  /** A start with no state known. */
  public ExternalStartRequest(long caseReference, ExternalUser user, ClientContext clientContext) {
    this(caseReference, user, clientContext, null);
  }

  /** A start with no client context or state known. */
  public ExternalStartRequest(long caseReference, ExternalUser user) {
    this(caseReference, user, ClientContext.none(), null);
  }
}
