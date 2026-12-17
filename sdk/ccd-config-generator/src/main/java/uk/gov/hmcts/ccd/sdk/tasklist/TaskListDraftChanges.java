package uk.gov.hmcts.ccd.sdk.tasklist;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * What one save changes in a draft. Each top-level key is replaced whole, or removed, so a part of an answer the
 * user took out does not survive; keys the save does not name are left as they are, so it cannot overwrite what a
 * colleague saved since.
 *
 * @param values keys to set, each to its new value
 * @param removedKeys keys to delete
 * @param savedPageIds pages to add to the draft's saved pages
 * @param unsavedPageIds pages to take out of the draft's saved pages
 */
public record TaskListDraftChanges(Map<String, JsonNode> values, Set<String> removedKeys, Set<String> savedPageIds,
                                   Set<String> unsavedPageIds) {

  public static final String SAVED_PAGE_IDS_KEY = "savedPageIds";

  public TaskListDraftChanges {
    values = Map.copyOf(values);
    removedKeys = Set.copyOf(removedKeys);
    savedPageIds = Set.copyOf(savedPageIds);
    unsavedPageIds = Set.copyOf(unsavedPageIds);
  }

  public boolean isEmpty() {
    return values.isEmpty() && removedKeys.isEmpty() && savedPageIds.isEmpty() && unsavedPageIds.isEmpty();
  }

  /**

   * The draft with these changes made to it; {@code draft} is left as it was.

   */
  public ObjectNode applyTo(JsonNode draft) {
    ObjectNode result = draft instanceof ObjectNode object ? object.deepCopy() : JsonNodeFactory.instance.objectNode();
    result.remove(removedKeys);
    values.forEach(result::set);
    if (!savedPageIds.isEmpty() || !unsavedPageIds.isEmpty()) {
      Set<String> pages = new TreeSet<>();
      if (result.get(SAVED_PAGE_IDS_KEY) instanceof ArrayNode existing) {
        existing.forEach(page -> pages.add(page.asText()));
      }
      pages.removeAll(unsavedPageIds);
      pages.addAll(savedPageIds);
      ArrayNode written = result.putArray(SAVED_PAGE_IDS_KEY);
      pages.forEach(written::add);
    }
    return result;
  }
}
