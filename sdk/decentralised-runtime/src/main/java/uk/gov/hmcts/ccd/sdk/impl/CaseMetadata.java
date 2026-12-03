package uk.gov.hmcts.ccd.sdk.impl;

/**
 * The stored case as it stands before an event, read when the event locks it, so nothing changes it
 * until the event commits.
 */
record CaseMetadata(long id, String state) {
}
