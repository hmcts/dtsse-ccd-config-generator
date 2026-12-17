package uk.gov.hmcts.divorce.simplecase;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.stereotype.Component;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListDraftChanges;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListDraftStore;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps the task list drafts in memory. A real service keeps them in its own table, one for each case, event and
 * user or organisation.
 */
@Component
@RequiredArgsConstructor
public class InMemoryTaskListDraftStore implements TaskListDraftStore {

    private final ObjectMapper mapper;
    private final Map<String, String> drafts = new ConcurrentHashMap<>();

    @Override
    public Optional<String> load(long caseReference, String eventId) {
        return Optional.ofNullable(drafts.get(key(caseReference, eventId)));
    }

    @Override
    @SneakyThrows
    public void patch(long caseReference, String eventId, TaskListDraftChanges changes) {
        drafts.compute(key(caseReference, eventId), (key, existing) -> write(
            changes.applyTo(read(existing == null ? "{}" : existing))));
    }

    @Override
    public void reset(long caseReference, String eventId) {
        drafts.put(key(caseReference, eventId), "{}");
    }

    private static String key(long caseReference, String eventId) {
        return caseReference + "/" + eventId;
    }

    @SneakyThrows
    private com.fasterxml.jackson.databind.JsonNode read(String json) {
        return mapper.readTree(json);
    }

    @SneakyThrows
    private String write(com.fasterxml.jackson.databind.JsonNode json) {
        return mapper.writeValueAsString(json);
    }
}
