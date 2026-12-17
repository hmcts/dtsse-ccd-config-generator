package uk.gov.hmcts.divorce.simplecase;

import org.springframework.stereotype.Component;
import uk.gov.hmcts.divorce.simplecase.model.SimpleCaseData;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What the claim task list event was submitted with, for the tests to read back.
 */
@Component
public class SimpleCaseClaims {

    private final Map<Long, SimpleCaseData> submitted = new ConcurrentHashMap<>();

    void record(long caseReference, SimpleCaseData claim) {
        submitted.put(caseReference, claim);
    }

    public SimpleCaseData submitted(long caseReference) {
        return submitted.get(caseReference);
    }
}
