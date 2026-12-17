package uk.gov.hmcts.ccd.sdk.tasklist;

/**
 * A section that applies to the case, its status and the page its link enters.
 *
 * @param <T> the case data the section's rules are evaluated against
 */
public record SectionStatus<T>(TaskListSection<T> section, TaskStatus status, String entryPage) {
}
