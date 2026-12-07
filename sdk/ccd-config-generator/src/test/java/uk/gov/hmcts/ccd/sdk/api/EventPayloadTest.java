package uk.gov.hmcts.ccd.sdk.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import uk.gov.hmcts.ccd.sdk.api.external.ClientContext;

public class EventPayloadTest {

  @Test
  public void constructorsDefaultClientContextAndState() {
    MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
    params.add("x", "1");

    EventPayload<String, String> start = new EventPayload<>(1L, "data", params);
    assertThat(start.caseReference()).isEqualTo(1L);
    assertThat(start.caseData()).isEqualTo("data");
    assertThat(start.urlParams().getFirst("x")).isEqualTo("1");
    assertThat(start.clientContext()).isEqualTo(ClientContext.none());
    assertThat(start.state()).isNull();

    AfterCommit afterCommit = new AfterCommit();
    EventPayload<String, String> withActions = new EventPayload<>(2L, "payload", params, afterCommit);
    assertThat(withActions.afterCommitActions()).isSameAs(afterCommit);
    assertThat(withActions.clientContext()).isEqualTo(ClientContext.none());

    ClientContext context = ClientContext.none();
    EventPayload<String, String> withContext =
        new EventPayload<>(3L, "payload", params, afterCommit, context);
    assertThat(withContext.clientContext()).isSameAs(context);
    assertThat(withContext.state()).isNull();
  }

  @Test
  public void afterCommitRegistersRunnableOnActions() {
    AfterCommit actions = new AfterCommit();
    EventPayload<String, String> payload =
        new EventPayload<>(4L, "data", new LinkedMultiValueMap<>(), actions, null, "OPEN");

    AtomicBoolean ran = new AtomicBoolean(false);
    payload.afterCommit(() -> ran.set(true));
    actions.run();

    assertThat(ran).isTrue();
    assertThat(payload.state()).isEqualTo("OPEN");
    assertThat(payload.clientContext()).isEqualTo(ClientContext.none());
  }
}
