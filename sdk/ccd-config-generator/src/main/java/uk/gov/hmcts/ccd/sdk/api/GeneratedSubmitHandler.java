package uk.gov.hmcts.ccd.sdk.api;

import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;
import uk.gov.hmcts.ccd.sdk.tasklist.GeneratedSubmission;

/**
 * The submit handler of an event the SDK generates, which is also given the values of the event's own generated
 * fields and a way to empty a task list draft.
 */
@FunctionalInterface
public interface GeneratedSubmitHandler<T, S> {

  SubmitResponse<S> submit(EventPayload<T, S> event, GeneratedSubmission generated);
}
