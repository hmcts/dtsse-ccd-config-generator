package uk.gov.hmcts.ccd.sdk;

/**
 * A case as its {@link CaseView} presents it.
 *
 * @param reference the case's 16 digit reference
 * @param caseTypeId the case's case type
 * @param state the case's stored state
 * @param revision the case's revision, which each event on it increments
 * @param data what the case type's {@link CaseView} returns for the case
 */
public record StoredCase<CaseType, StateType extends Enum<StateType>>(
    long reference,
    String caseTypeId,
    StateType state,
    long revision,
    CaseType data
) {
}
