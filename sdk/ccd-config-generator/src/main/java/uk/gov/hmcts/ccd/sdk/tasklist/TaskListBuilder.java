package uk.gov.hmcts.ccd.sdk.tasklist;

import com.google.common.base.Strings;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import uk.gov.hmcts.ccd.sdk.api.HasRole;

/**
 * What a service declares of an event's task list in {@code EventBuilder.taskList}.
 */
public final class TaskListBuilder {

  public static final String DEFAULT_INCOMPLETE_MESSAGE = "Complete every section of the task list before submitting";

  private String tabId;
  private String tabLabel;
  private String submitSectionId;
  private String incompleteMessage = DEFAULT_INCOMPLETE_MESSAGE;
  private SummaryPage summaryPage;
  private String summaryUnavailable;
  private StartAgain startAgain;
  private Set<String> startAgainRoles = Set.of();
  private Intro intro;
  private CancelLink cancelLink;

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

  /**
   * Adds a read-only page that lists every answer given so far, as the first page of the submit section. Manage
   * Case's own check your answers page only lists the pages visited in the current session, so a task list event
   * needs its own.
   *
   * @param pageId the ID of the generated page
   * @param label the page's title
   * @param intro the text above the answers
   */
  public TaskListBuilder summaryPage(String pageId, String label, String intro) {
    return summaryPage(null, pageId, label, intro);
  }

  /**
   * As {@link #summaryPage(String, String, String)}, as the first page of the named section instead of the submit
   * section.
   */
  public TaskListBuilder summaryPage(String sectionId, String pageId, String label, String intro) {
    require("summaryPage", "pageId", pageId);
    require("summaryPage", "label", label);
    require("summaryPage", "intro", intro);
    if (sectionId != null) {
      require("summaryPage", "sectionId", sectionId);
    }
    this.summaryPage = new SummaryPage(sectionId, pageId, label, intro);
    return this;
  }

  /**
   * The HTML the summary page shows in place of the answers when they cannot be summarised, so the page is still
   * shown. Without it the page is hidden in that case. The build fails when the event declares no summary page.
   */
  public TaskListBuilder summaryUnavailable(String html) {
    require("summaryUnavailable", "html", html);
    this.summaryUnavailable = html;
    return this;
  }

  /**
   * Lets the user delete the answers they have saved and begin again, from a link on the task list. The SDK adds a
   * small event for it, named {@code <event>StartAgain}, which asks the question and empties the draft on a Yes.
   *
   * @param linkText the text of the link on the task list tab
   * @param eventName the name of the generated event and the title of its page, at most 30 characters
   * @param warning the text above the question
   * @param question the Yes or No question
   */
  public TaskListBuilder startAgain(String linkText, String eventName, String warning, String question) {
    return startAgain(linkText, eventName, warning, question, null);
  }

  /**
   * As {@link #startAgain(String, String, String, String)}, with the label of the generated event's end button
   * instead of "Save and continue".
   *
   * @param endButtonLabel the label of the button that submits the question, or null for the default
   */
  public TaskListBuilder startAgain(String linkText, String eventName, String warning, String question,
                                    String endButtonLabel) {
    require("startAgain", "linkText", linkText);
    require("startAgain", "eventName", eventName);
    require("startAgain", "warning", warning);
    require("startAgain", "question", question);
    if (endButtonLabel != null) {
      require("startAgain", "endButtonLabel", endButtonLabel);
    }
    this.startAgain = new StartAgain(linkText, eventName, warning, question, endButtonLabel);
    return this;
  }

  /**
   * The roles that can submit the start again event. By default it has the grants of the task list event, except for
   * history-only roles. The build fails when a role named here has no grant that includes C on the task list event,
   * or is history-only there, or when the event has no start again.
   */
  public TaskListBuilder startAgainRoles(HasRole... roles) {
    if (roles == null || roles.length == 0 || Arrays.stream(roles).anyMatch(role -> role == null)) {
      throw new IllegalArgumentException("taskList(...).startAgainRoles: name at least one role, none of them null");
    }
    this.startAgainRoles = new LinkedHashSet<>(Arrays.stream(roles).map(HasRole::getRole).toList());
    return this;
  }

  /**
   * The heading and text above the task list, for a task list nothing has been entered in, and for one the user is
   * resuming.
   */
  public TaskListBuilder intro(String startHeading, String startText, String resumeHeading, String resumeText) {
    require("intro", "startHeading", startHeading);
    require("intro", "startText", startText);
    require("intro", "resumeHeading", resumeHeading);
    require("intro", "resumeText", resumeText);
    this.intro = new Intro(startHeading, startText, resumeHeading, resumeText);
    return this;
  }

  /**
   * A link below the task list, to leave it.
   */
  public TaskListBuilder cancelLink(String text, String href) {
    require("cancelLink", "text", text);
    require("cancelLink", "href", href);
    this.cancelLink = new CancelLink(text, href);
    return this;
  }

  /**
   * The page that lists the answers.
   *
   * @param sectionId the section it opens, or null for the submit section
   */
  public record SummaryPage(String sectionId, String pageId, String label, String intro) {
  }

  public record StartAgain(String linkText, String eventName, String warning, String question,
                           String endButtonLabel) {
  }

  public record Intro(String startHeading, String startText, String resumeHeading, String resumeText) {
  }

  public record CancelLink(String text, String href) {
  }

  SummaryPage getSummaryPage() {
    return summaryPage;
  }

  String getSummaryUnavailable() {
    return summaryUnavailable;
  }

  Set<String> getStartAgainRoles() {
    return startAgainRoles;
  }

  StartAgain getStartAgain() {
    return startAgain;
  }

  Intro getIntro() {
    return intro;
  }

  CancelLink getCancelLink() {
    return cancelLink;
  }

  /**
   * The section the summary page opens: the one named, otherwise the submit section.
   */
  String getSummarySectionId() {
    return summaryPage == null ? null : summaryPage.sectionId() == null ? submitSectionId : summaryPage.sectionId();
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

  private static void require(String method, String argument, String value) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("taskList(...).%s: %s must not be null or blank".formatted(method, argument));
    }
  }

  private static String humanise(String id) {
    if (id == null || id.isEmpty()) {
      return id;
    }
    String spaced = id.replaceAll("([a-z0-9])([A-Z])", "$1 $2").replace('-', ' ').replace('_', ' ').toLowerCase();
    return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
  }
}
