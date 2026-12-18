package uk.gov.hmcts.ccd.sdk.tasklist;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

/**
 * Checks on the JSON of an answer that the summary and a service's own formatting both need.
 */
public final class SummaryValues {

  /** The members of an address, in the order the summary writes them. */
  public static final List<String> ADDRESS_PARTS = List.of("AddressLine1", "AddressLine2", "AddressLine3",
      "PostTown", "County", "PostCode", "Country");

  private SummaryValues() {
  }

  /**
   * Whether the object is an address: it names a line or a postcode, and every member it holds is a member of
   * AddressUK or AddressGlobal, so a complex that merely has a PostCode among its own members is not taken for one.
   */
  public static boolean isAddress(JsonNode value) {
    if (value == null || !value.isObject() || !value.has("AddressLine1") && !value.has("PostCode")) {
      return false;
    }
    return value.properties().stream().allMatch(entry -> ADDRESS_PARTS.contains(entry.getKey()));
  }
}
