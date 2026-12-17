package uk.gov.hmcts.ccd.sdk.tasklist;

import com.google.common.base.Strings;

/**

 * What a service declares of an event's task list in {@code EventBuilder.taskList}.

 */
public final class TaskListBuilder {

  public static final String DEFAULT_INCOMPLETE_MESSAGE = "Complete every section of the task list before submitting";

  private String tabId;
  private String tabLabel;
  private String submitSectionId;
  private String incompleteMessage = DEFAULT_INCOMPLETE_MESSAGE;

  /**

   * The case tab the task list is drawn on, added to the case type when the service has not declared it.

   */
  public TaskListBuilder tab(String tabId) {
    return tab(tabId, null);
  }

  /**

   * As {@link #tab(String)}, with the label of the tab when the SDK adds it.

   */
  public TaskListBuilder tab(String tabId, String tabLabel) {
    this.tabId = tabId;
    this.tabLabel = tabLabel;
    return this;
  }

  /**
   * The section that submits the event. It is not available until every other section that applies is done, and
   * the event cannot be submitted until they are.
   */
  public TaskListBuilder submitSection(String sectionId) {
    this.submitSectionId = sectionId;
    return this;
  }

  /**

   * The error a submission refused for an incomplete task list returns.

   */
  public TaskListBuilder incompleteMessage(String message) {
    this.incompleteMessage = message;
    return this;
  }

  String getTabId() {
    return tabId;
  }

  String getTabLabel() {
    return Strings.isNullOrEmpty(tabLabel) ? humanise(tabId) : tabLabel;
  }

  String getSubmitSectionId() {
    return submitSectionId;
  }

  String getIncompleteMessage() {
    return incompleteMessage;
  }

  private static String humanise(String id) {
    if (id == null || id.isEmpty()) {
      return id;
    }
    String spaced = id.replaceAll("([a-z0-9])([A-Z])", "$1 $2").replace('-', ' ').replace('_', ' ').toLowerCase();
    return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
  }
}
