package uk.gov.hmcts.ccd.sdk.tasklist;

/**
 * Empties the draft of a task list event, as the runtime does for the handler of a generated event.
 */
@FunctionalInterface
public interface TaskListDraftResetter {

  void reset(long caseReference, String taskListEventId);
}
