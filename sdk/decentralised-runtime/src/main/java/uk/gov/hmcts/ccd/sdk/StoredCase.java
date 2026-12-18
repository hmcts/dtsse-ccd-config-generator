package uk.gov.hmcts.ccd.sdk;

/**
 * A case as its {@link CaseView} presents it.
 *
 * @param state the case's stored state
 * @param revision the case's revision, which each event on it increments
 * @param data what the case type's {@link CaseView} returns for the case
 */
public record StoredCase<CaseType, StateType extends Enum<StateType>>(
    StateType state,
    long revision,
    CaseType data
) {
}
