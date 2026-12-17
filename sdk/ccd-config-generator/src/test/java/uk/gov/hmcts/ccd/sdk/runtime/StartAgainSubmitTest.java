package uk.gov.hmcts.ccd.sdk.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import org.springframework.util.LinkedMultiValueMap;
import uk.gov.hmcts.ccd.sdk.api.AfterCommit;
import uk.gov.hmcts.ccd.sdk.api.EventPayload;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;
import uk.gov.hmcts.ccd.sdk.tasklist.GeneratedSubmission;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListCase;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListFixtures;
import uk.gov.hmcts.reform.fpl.enums.State;

/**
 * The handler of the generated start again event, for what a running CCD does not reach: a rollback, an answer other
 * than Yes, and a store that fails.
 */
public class StartAgainSubmitTest {

  private static final String CONFIRM = "makeClaimStartAgainConfirm";

  private final List<String> resets = new ArrayList<>();
  private final AfterCommit afterCommit = new AfterCommit();
  private boolean failing;

  private SubmitResponse<State> submit(JsonNode answer) {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")
        .startAgain("Start again", "Start your claim again", "Warn", "Ask?")).fields()
        .section("a", "A", s -> { }).page("p").mandatory(TaskListCase::getCountry);
    var event = builder.build().getEvents().get("makeClaimStartAgain");
    Map<String, JsonNode> own = answer == null ? Map.of() : Map.of(CONFIRM, answer);
    return event.submit(new EventPayload<>(7L, new TaskListCase(), new LinkedMultiValueMap<>(), afterCommit),
        new GeneratedSubmission(own, (reference, eventId) -> {
          resets.add(reference + "/" + eventId);
          if (failing) {
            throw new IllegalStateException("the store is down");
          }
        }), null);
  }

  @Test
  public void yesEmptiesTheDraftOnlyOnceTheEventHasCommitted() {
    var response = submit(TextNode.valueOf("Yes"));

    assertThat(response.getErrors()).isNullOrEmpty();
    assertThat(response.getState()).isNull();
    assertThat(resets).as("a rollback never runs the after-commit work, so the draft stays").isEmpty();
    afterCommit.run();
    assertThat(resets).containsExactly("7/makeClaim");
  }

  @Test
  public void anythingButYesNeverReachesTheStore() {
    for (JsonNode answer : new JsonNode[] {TextNode.valueOf("No"), TextNode.valueOf("maybe"), TextNode.valueOf(""),
        null}) {
      submit(answer);
    }

    afterCommit.run();
    assertThat(resets).isEmpty();
  }

  @Test
  public void callingTheHandlerWithoutGeneratedFieldsIsNotAConfirmation() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.event(builder).taskList(t -> t.tab("nextSteps")
        .startAgain("Start again", "Start your claim again", "Warn", "Ask?")).fields()
        .section("a", "A", s -> { }).page("p").mandatory(TaskListCase::getCountry);
    var event = builder.build().getEvents().get("makeClaimStartAgain");

    var response = event.getSubmitHandler().submit(new EventPayload<>(7L, new TaskListCase(),
        new LinkedMultiValueMap<>(), afterCommit));

    assertThat(response.getErrors()).isNullOrEmpty();
    afterCommit.run();
    assertThat(resets).isEmpty();
  }

  @Test
  public void aStoreFailingAfterTheCommitDoesNotFailTheRequest() {
    failing = true;
    submit(TextNode.valueOf("Yes"));

    afterCommit.run();

    assertThat(resets).hasSize(1);
  }
}
