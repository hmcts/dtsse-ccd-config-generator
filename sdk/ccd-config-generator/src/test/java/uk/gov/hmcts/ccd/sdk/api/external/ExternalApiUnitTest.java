package uk.gov.hmcts.ccd.sdk.api.external;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.Test;
import uk.gov.hmcts.ccd.sdk.api.AfterCommit;

public class ExternalApiUnitTest {

  @Test
  public void clientContextReadsAndRejectsInvalidTypes() {
    assertThat(ClientContext.none().as(String.class)).isEmpty();

    ClientContext context = ClientContext.reading(type -> {
      if (type == Integer.class) {
        throw new IllegalArgumentException("no");
      }
      return type == String.class ? "chosen" : null;
    });
    assertThat(context.as(String.class)).contains("chosen");
    assertThat(context.as(Long.class)).isEmpty();
    assertThatThrownBy(() -> context.as(Integer.class))
        .isInstanceOf(ExternalRejectionException.class)
        .hasMessageContaining("Integer");
  }

  @Test
  public void rejectionRequiresErrorsAndBecauseBuildsException() {
    assertThatThrownBy(() -> new ExternalRejection<>(List.of()))
        .isInstanceOf(IllegalArgumentException.class);

    ExternalRejectionException thrown = ExternalRejection.because("a", "b");
    assertThat(thrown.errors()).containsExactly("a", "b");
    assertThat(thrown.getMessage()).contains("a", "b");
  }

  @Test
  public void startAndSubmitRequestConvenienceConstructors() {
    ExternalUser user = new ExternalUser("uid", null, "Bearer t");
    assertThat(user.roles()).isEmpty();
    assertThat(user.toString()).contains("uid").doesNotContain("Bearer");

    ExternalStartRequest start = new ExternalStartRequest(1L, user);
    assertThat(start.clientContext()).isEqualTo(ClientContext.none());
    assertThat(start.state()).isNull();
    assertThat(new ExternalStartRequest(1L, user, ClientContext.none()).state()).isNull();

    AfterCommit afterCommit = new AfterCommit();
    ExternalSubmitRequest<String> submit =
        new ExternalSubmitRequest<>(2L, "payload", user, afterCommit);
    assertThat(submit.state()).isNull();
    boolean[] ran = {false};
    submit.afterCommit(() -> ran[0] = true);
    afterCommit.run();
    assertThat(ran[0]).isTrue();
  }

  @Test
  public void submitResponseAcceptedCanMoveState() {
    ExternalSubmitResponse.Accepted<String> accepted =
        ExternalSubmitResponse.accepted("sum", "desc");
    assertThat(accepted.state()).isNull();
    assertThat(accepted.movingTo("DONE").state()).isEqualTo("DONE");
    ExternalSubmitResponse<String> rejected = ExternalSubmitResponse.rejected("no");
    assertThat(rejected).isInstanceOf(ExternalRejection.class);
    assertThat(((ExternalRejection<String>) rejected).errors()).containsExactly("no");
  }

  @Test
  public void externalEventIdFactories() {
    ExternalEventId<Void, String> noStart = ExternalEventId.of("evt", String.class);
    assertThat(noStart.startType()).isNull();
    assertThat(ExternalEventId.of("evt", Integer.class, String.class).startType())
        .isEqualTo(Integer.class);
  }
}
