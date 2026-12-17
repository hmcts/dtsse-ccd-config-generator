package uk.gov.hmcts.ccd.sdk.tasklist;

import java.util.Optional;

/**
 * Where a service keeps the answers a user has saved for a task list event, one draft for each case, event and
 * whoever the service says the draft belongs to, such as the user or their organisation.
 *
 * <p>A draft is one JSON object of the case data's keys, with the pages the user has saved recorded in it under
 * {@link TaskListDraftChanges#SAVED_PAGE_IDS_KEY}. The SDK works out what to write; the store applies it, and
 * {@link TaskListDraftChanges#applyTo} does so for a store that keeps the document as one value. Calls run in the
 * event's transaction where there is one.
 */
public interface TaskListDraftStore {

  /**
   * The draft as JSON, or empty when none has been saved.
   */
  Optional<String> load(long caseReference, String eventId);

  /**
   * Applies the changes to the draft, creating it when there is none.
   *
   * <p>Must be atomic for a draft: two concurrent patches must both take effect, with no lost update. A store that
   * keeps the document as one value reads it, calls {@link TaskListDraftChanges#applyTo} and writes the result in
   * one transaction that locks the row (for example {@code SELECT ... FOR UPDATE}), or writes with a version check
   * and repeats the read, apply and write when another patch got in first. {@code applyTo} has no side effects, so
   * repeating it is safe.
   */
  void patch(long caseReference, String eventId, TaskListDraftChanges changes);

  /**
   * Empties the draft, by deleting it or leaving it empty. Either way a completing submit made from a stale page
   * finds no progress and is refused, unless the service's {@link TaskListHooks#submitWithoutDraftAllowed} allows it.
   *
   * <p>The start again event calls it in its submit handler, and a failure fails the event, so the user is not told
   * their answers were deleted when they were not. A store that is not in the event's transaction does not get the
   * draft back if something later in the submission rolls back. After a completing submission of the task list
   * event itself the runtime calls it once the event has committed; a failure there is logged and does not fail the
   * request, as the event is saved, and a draft left over is harmless because the next completing submit starts a new
   * draft cycle.
   */
  void reset(long caseReference, String eventId);
}
