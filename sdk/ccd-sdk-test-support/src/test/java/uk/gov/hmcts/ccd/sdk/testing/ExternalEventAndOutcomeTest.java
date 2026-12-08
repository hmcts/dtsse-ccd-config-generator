package uk.gov.hmcts.ccd.sdk.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

class ExternalEventAndOutcomeTest {

  private final ObjectMapper mapper = new ObjectMapper();

  @Test
  void startAndSubmitHelpersCoverAcceptedRejectedAndFailedPaths() throws Exception {
    ExternalEvent.Started<String> okStart = new ExternalEvent.Started<>("payload", List.of());
    ExternalEvent.Started<String> rejectedStart = new ExternalEvent.Started<>(null, List.of("blocked"));
    var row = new CcdEventTestSupport.RowChange(
        "public",
        "cases",
        CcdEventTestSupport.RowChange.Operation.UPDATE,
        null,
        mapper.readTree("{\"x\":1}"));

    ExternalOutcome accepted = new ExternalOutcome(
        200,
        null,
        List.of(),
        new CcdEventTestSupport.Audit(1L, "evt", 1, 1L, "user", "sum", "desc"),
        () -> List.of(row)
    );
    ExternalOutcome rejected = new ExternalOutcome(422, null, List.of("bad"), null, List::of);
    ExternalOutcome failed = new ExternalOutcome(500, "boom", List.of(), null, List::of);

    ExternalEvent<String, String> event = new ExternalEvent<>(
        "note",
        driver -> driver.clientContext() == null ? okStart : rejectedStart,
        (driver, payload) -> "fail".equals(payload) ? failed
            : "reject".equals(payload) ? rejected : accepted,
        ExternalEvent.Driver.DEFAULT
    );

    assertThat(event.start()).isEqualTo("payload");
    assertThat(event.withClientContext("ctx").startExpectingRejection()).containsExactly("blocked");
    assertThat(event.submitExpectingSuccess("ok").accepted()).isTrue();
    assertThat(event.submitExpectingRejection("reject").errors()).containsExactly("bad");
    assertThat(event.submitExpectingFailure("fail", 500).status()).isEqualTo(500);

    assertThat(accepted.accepted()).isTrue();
    assertThat(accepted.status()).isEqualTo(200);
    assertThat(accepted.audit()).isNotNull();
    assertThat(accepted.changes("cases")).hasSize(1);
    assertThat(accepted.changed("cases", Value.class)).isEqualTo(new Value(1));
    assertThat(accepted.toString()).isEqualTo("accepted");
    assertThat(rejected.toString()).contains("errors");
    assertThat(failed.body()).isEqualTo("boom");
    assertThat(failed.toString()).contains("HTTP 500");
  }

  @Test
  void asSwitchesTheDriverActor() throws Exception {
    var ctor = CcdEventTestSupport.Actor.class.getDeclaredConstructor(String.class, ActorDetails.class);
    ctor.setAccessible(true);
    var actor = ctor.newInstance("Bearer actor", ActorDetails.of("Ann", "Other", "caseworker"));

    ExternalEvent<String, String> event = new ExternalEvent<>(
        "note",
        driver -> new ExternalEvent.Started<>(
            driver.actor() == null ? "anon" : driver.actor().authorisation(), List.of()),
        (driver, payload) -> new ExternalOutcome(200, null, List.of(), null, List::of),
        ExternalEvent.Driver.DEFAULT
    );

    assertThat(event.start()).isEqualTo("anon");
    assertThat(event.as(actor).start()).isEqualTo("Bearer actor");
  }

  public record Value(int x) {
  }

  @Test
  void startAndSubmitHelpersThrowWhenExpectationMismatches() {
    ExternalEvent<String, String> event = new ExternalEvent<>(
        "note",
        driver -> new ExternalEvent.Started<>("payload", List.of()),
        (driver, payload) -> new ExternalOutcome(200, null, List.of(), null, List::of),
        ExternalEvent.Driver.DEFAULT
    );

    assertThatThrownBy(event::startExpectingRejection).isInstanceOf(AssertionError.class);
    assertThatThrownBy(() -> event.submitExpectingSuccess("x")).isInstanceOf(AssertionError.class);
    assertThatThrownBy(() -> event.submitExpectingRejection("x")).isInstanceOf(AssertionError.class);
    assertThatThrownBy(() -> event.submitExpectingFailure("x", 500)).isInstanceOf(AssertionError.class);

    ExternalEvent<String, String> rejectStart = new ExternalEvent<>(
        "note",
        driver -> new ExternalEvent.Started<>(null, List.of("no")),
        (driver, payload) -> new ExternalOutcome(
            200,
            null,
            List.of(),
            new CcdEventTestSupport.Audit(1L, "evt", 1, 1L, "user", null, null),
            List::of),
        ExternalEvent.Driver.DEFAULT
    );
    assertThatThrownBy(rejectStart::start).isInstanceOf(AssertionError.class);
  }
}
