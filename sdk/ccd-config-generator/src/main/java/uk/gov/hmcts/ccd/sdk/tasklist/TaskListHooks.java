package uk.gov.hmcts.ccd.sdk.tasklist;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Optional;
import java.util.Set;

/**
 * The rules a service adds to its task list events, as a bean per case data type. Every method has a default that
 * adds nothing, so a service implements only the ones it needs.
 *
 * @param <T> the case data
 */
public interface TaskListHooks<T> {

  /**
   * Case types this applies to; empty means every case type with this case data class.
   */
  default Set<String> caseTypeIds() {
    return Set.of();
  }

  /**
   * Whether the task list is used for the current user, case and event. When it is not, the SDK leaves the event's
   * pages, submission and case view alone. The current user is the service's to read, from its own security context.
   */
  default boolean usesTaskList(long caseReference, String eventId) {
    return true;
  }

  /**
   * Works out, in place, the flags that the event's callbacks set from the answers and that show conditions read.
   * It is applied again to the answers when statuses are worked out, so a flag set by a callback earlier cannot go
   * stale when the answer it came from is changed.
   */
  default void deriveRouting(T data) {
  }

  /**
   * Keys of a saved draft that are not answers to bring back, such as routing read live.
   */
  default Set<String> ignoredDraftKeys(JsonNode draft) {
    return Set.of();
  }

  /**
   * Whether a submission completes the event, as opposed to saving it for later. Only a completing submission has
   * to find every section done, and only it discards the draft.
   */
  default boolean completesEvent(T data) {
    return true;
  }

  /**
   * Whether a completing submission with no saved draft for the event, or one with nothing in it, may go through
   * without every section being done. By default it may not: a user who has not worked through the task list, or
   * a stale page of one already submitted, is refused. A service that submits the event from an API with the full
   * payload, not through the pages, says so here.
   */
  default boolean submitWithoutDraftAllowed(T caseData) {
    return false;
  }

  /**
   * As {@link #submitWithoutDraftAllowed(Object)}, told which case and event the submission is for. The SDK calls
   * this one. An empty draft counts as no draft, so a service that must refuse a stale submit after it emptied the
   * draft, for example when the user started again, can decide from its own store here, such as allowing it only
   * when no draft for the case and event has ever existed.
   */
  default boolean submitWithoutDraftAllowed(long caseReference, String eventId, T caseData) {
    return submitWithoutDraftAllowed(caseData);
  }

  /**
   * How the summary page writes an answer, as plain text that the SDK HTML-escapes, a line break as a new line. Empty
   * leaves it to the SDK, which formats by the answer's type. Called for each answer that is listed, with the ID of
   * the field, a member of a complex given as {@code parent.member}, and its JSON value.
   */
  default Optional<String> formatSummaryValue(String fieldId, JsonNode value) {
    return Optional.empty();
  }

  /**
   * As {@link #formatSummaryValue(String, JsonNode)}, also told the Java type and member of the answer, so a service
   * can act on its own annotations. The SDK calls this one. It is also called for each item of a collection, after
   * the call for the whole collection, with the ID and member of the collection, the type of its items and
   * {@link SummaryField#item()} true, whatever the item is, such as an address or a document. By default it calls
   * the other.
   */
  default Optional<String> formatSummaryValue(SummaryField field, JsonNode value) {
    return formatSummaryValue(field.id(), value);
  }
}
