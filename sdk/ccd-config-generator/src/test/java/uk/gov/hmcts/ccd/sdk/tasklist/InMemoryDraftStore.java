package uk.gov.hmcts.ccd.sdk.tasklist;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import lombok.SneakyThrows;

/** Keeps drafts as JSON text, one for each case and event, as a service's table would. */
public class InMemoryDraftStore implements TaskListDraftStore {

  private static final ObjectMapper MAPPER = new ObjectMapper();

  private final Map<String, String> drafts = new HashMap<>();
  public int patches;
  public int loads;

  @Override
  public Optional<String> load(long caseReference, String eventId) {
    loads++;
    return Optional.ofNullable(drafts.get(caseReference + "/" + eventId));
  }

  @Override
  @SneakyThrows
  public void patch(long caseReference, String eventId, TaskListDraftChanges changes) {
    patches++;
    JsonNode existing = MAPPER.readTree(drafts.getOrDefault(caseReference + "/" + eventId, "{}"));
    drafts.put(caseReference + "/" + eventId, MAPPER.writeValueAsString(changes.applyTo(existing)));
  }

  @Override
  public void reset(long caseReference, String eventId) {
    drafts.put(caseReference + "/" + eventId, "{}");
  }

  @SneakyThrows
  public JsonNode draft(long caseReference, String eventId) {
    return MAPPER.readTree(drafts.getOrDefault(caseReference + "/" + eventId, "{}"));
  }

  public void putRaw(long caseReference, String eventId, String text) {
    drafts.put(caseReference + "/" + eventId, text);
  }

  @SneakyThrows
  public void put(long caseReference, String eventId, String json) {
    drafts.put(caseReference + "/" + eventId, MAPPER.writeValueAsString(MAPPER.readTree(json)));
  }
}
