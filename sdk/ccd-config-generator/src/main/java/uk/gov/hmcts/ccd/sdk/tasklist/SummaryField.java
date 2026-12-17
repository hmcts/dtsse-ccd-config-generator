package uk.gov.hmcts.ccd.sdk.tasklist;

import com.fasterxml.jackson.databind.JavaType;
import java.lang.reflect.AnnotatedElement;

/**
 * The answer a summary value belongs to, given to {@link TaskListHooks#formatSummaryValue(SummaryField,
 * com.fasterxml.jackson.databind.JsonNode)}.
 *
 * @param id the ID of the field, a member of a complex given as {@code parent.member}
 * @param type the Java type of the value, which for an item of a collection is the item's type; null when the case
 *     data has no member of that name
 * @param member the field or getter of the case data that holds the answer, so a service can read its own
 *     annotations; for an item of a collection it is the collection's member; null when the case data has none
 */
public record SummaryField(String id, JavaType type, AnnotatedElement member) {
}
