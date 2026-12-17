package uk.gov.hmcts.ccd.sdk.tasklist;

/**
 * Whether the task list of an event is used for the current user, as the service's hooks decide.
 */
@FunctionalInterface
public interface TaskListAccess {

  boolean allows(long caseReference, String taskListEventId);
}
