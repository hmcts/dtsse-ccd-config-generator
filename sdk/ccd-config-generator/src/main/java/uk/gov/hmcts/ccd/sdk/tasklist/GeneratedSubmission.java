package uk.gov.hmcts.ccd.sdk.tasklist;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;

/**
 * What the runtime gives the handler of an event the SDK generated, beyond the case: the values of the event's own
 * generated fields, which are not part of the case data, a way to empty a task list draft, and whether the task list
 * is used for the current user.
 */
public record GeneratedSubmission(Map<String, JsonNode> ownFields, TaskListDraftResetter resetter,
                                  TaskListAccess access) {

  public GeneratedSubmission(Map<String, JsonNode> ownFields, TaskListDraftResetter resetter) {
    this(ownFields, resetter, (caseReference, taskListEventId) -> true);
  }
}
