package uk.gov.hmcts.ccd.sdk.tasklist;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**

 * What a task list shows beside a section.

 */
@Getter
@RequiredArgsConstructor
public enum TaskStatus {

  AVAILABLE("Available", "blue"),
  IN_PROGRESS("In progress", "yellow"),
  DONE("Done", "green"),
  NOT_AVAILABLE_YET("Not available yet", "grey");

  private final String label;
  private final String tagColour;

  /**

   * Whether the section's row links to its entry page.

   */
  public boolean isLinked() {
    return this != NOT_AVAILABLE_YET;
  }
}
