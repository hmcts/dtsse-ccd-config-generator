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
 * @param member a synthetic {@link AnnotatedElement} that carries the annotations Jackson merges from the case data
 *     member that holds the answer: its field, getter and setter together. It is not a {@code Field} or a
 *     {@code Method}, so read annotations from it with {@code getAnnotation}. For an item of a collection it is the
 *     collection's member; null when the case data has none
 * @param item true when the call is for one item of a collection, whose {@code id} and {@code member} are the
 *     collection's; false for the whole answer, including a whole collection
 * @param money true when the case data member is declared {@code @CCD(typeOverride = MoneyGBP)}, so the value is an
 *     amount in pence; the SDK's own rule, which does not look for any other annotation
 */
public record SummaryField(String id, JavaType type, AnnotatedElement member, boolean item, boolean money) {
}
