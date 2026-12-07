package uk.gov.hmcts.ccd.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import org.junit.Test;
import uk.gov.hmcts.ccd.sdk.api.Event;
import uk.gov.hmcts.ccd.sdk.api.Permission;
import uk.gov.hmcts.ccd.sdk.api.Webhook;
import uk.gov.hmcts.ccd.sdk.api.callback.AboutToStartOrSubmitResponse;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalEventId;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalRejection;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalStartResponse;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalSubmitResponse;
import uk.gov.hmcts.reform.fpl.enums.State;
import uk.gov.hmcts.reform.fpl.enums.UserRole;
import uk.gov.hmcts.reform.fpl.model.CaseData;

public class EventBuilderCoverageTest {

  @Test
  public void configuresDisplayFlagsCallbacksAndGrants() {
    Event.EventBuilder<CaseData, UserRole, State> builder = Event.EventBuilder.builder(
        "evt", CaseData.class, new PropertyUtils(), Set.of(State.Open), Set.of(State.Submitted)
    );

    builder.name("Named")
        .description("Described")
        .showSummary()
        .showSummary(false)
        .showEventNotes()
        .significant()
        .canSaveDraft()
        .publishToCamunda()
        .publishToCamunda(false)
        .ttlIncrement(3)
        .nonConcurrent()
        .explicitGrants()
        .grant(Permission.C, UserRole.LOCAL_AUTHORITY)
        .grant(Set.of(Permission.R, Permission.U), UserRole.HMCTS_ADMIN)
        .grantHistoryOnly(UserRole.CAFCASS)
        .retries(0)
        .retries(Webhook.AboutToStart, "1,2")
        .aboutToStartCallback(details -> typedResponse(details.getData()))
        .aboutToStartCallback(details -> typedResponse(details.getData()), 1, 2)
        .aboutToSubmitCallback((details, before) -> typedResponse(details.getData()))
        .aboutToSubmitCallback((details, before) -> typedResponse(details.getData()), 3)
        .submittedCallback((details, before) -> null)
        .submittedCallback((details, before) -> null, 4)
        .startHandler(event -> event.caseData())
        .submitHandler(event -> SubmitResponse.<State>builder().state(State.Submitted).build());

    Event<CaseData, UserRole, State> event = builder.build();
    assertThat(event.getName()).isEqualTo("Named");
    assertThat(event.getDescription()).isEqualTo("Described");
    assertThat(event.isShowSummary()).isFalse();
    assertThat(event.isShowEventNotes()).isTrue();
    assertThat(event.isSignificant()).isTrue();
    assertThat(event.isCanSaveDraft()).isTrue();
    assertThat(event.isPublishToCamunda()).isFalse();
    assertThat(event.getTtlIncrement()).isEqualTo(3);
    assertThat(event.isConcurrent()).isFalse();
    assertThat(event.isExplicitGrants()).isTrue();
    assertThat(event.getHistoryOnlyRoles()).contains(UserRole.CAFCASS.getRole());
    assertThat(event.getRetries().get(Webhook.AboutToStart)).isEqualTo("1,2");
    assertThat(event.getAboutToStartCallback()).isNotNull();
    assertThat(event.getAboutToSubmitCallback()).isNotNull();
    assertThat(event.getSubmittedCallback()).isNotNull();
  }

  @Test
  public void externalHandlersMapAcceptedRejectedAndThrownRejections() {
    Event.EventBuilder<CaseData, UserRole, State> builder = Event.EventBuilder.builder(
        "note", CaseData.class, new PropertyUtils(), Set.of(State.Open), Set.of(State.Open)
    );
    ExternalEventId<String, String> id = ExternalEventId.of("note", String.class, String.class);

    builder.external(id, request -> ExternalSubmitResponse.<State>accepted("sum", "desc").movingTo(State.Open));
    assertThat(builder.build().getSubmitType()).isEqualTo(String.class);
    assertThat(builder.build().getStartType()).isEqualTo(String.class);

    Event.EventBuilder<CaseData, UserRole, State> rejectedBuilder = Event.EventBuilder.builder(
        "reject", CaseData.class, new PropertyUtils(), Set.of(State.Open), Set.of(State.Open)
    );
    rejectedBuilder.external(ExternalEventId.of("reject", String.class),
        request -> new ExternalRejection<>(List.of("nope")));
    assertThat(rejectedBuilder.build().getSubmitType()).isEqualTo(String.class);

    Event.EventBuilder<CaseData, UserRole, State> throwBuilder = Event.EventBuilder.builder(
        "throw", CaseData.class, new PropertyUtils(), Set.of(State.Open), Set.of(State.Open)
    );
    throwBuilder.external(ExternalEventId.of("throw", String.class), request -> {
      throw ExternalRejection.because("bad");
    });
    assertThat(throwBuilder.build().getSubmitType()).isEqualTo(String.class);

    Event.EventBuilder<CaseData, UserRole, State> startBuilder = Event.EventBuilder.builder(
        "start", CaseData.class, new PropertyUtils(), Set.of(State.Open), Set.of(State.Open)
    );
    startBuilder.external(id, request -> ExternalSubmitResponse.<State>accepted("s", "d").movingTo(State.Open));
    startBuilder.externalStartHandler(request -> ExternalStartResponse.started("payload"));
    assertThat(startBuilder.build().getStartType()).isEqualTo(String.class);
  }

  @Test
  public void rejectsConflictingCallbackHandlersAndUrls() {
    Event.EventBuilder<CaseData, UserRole, State> builder = Event.EventBuilder.builder(
        "conflict", CaseData.class, new PropertyUtils(), Set.of(State.Open), Set.of(State.Open)
    );
    builder.aboutToStartCallback("${URL}/start");
    assertThatThrownBy(() -> builder.aboutToStartCallback(details -> typedResponse(details.getData())))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("both a handler and a callback URL");

    Event.EventBuilder<CaseData, UserRole, State> submit = Event.EventBuilder.builder(
        "submit", CaseData.class, new PropertyUtils(), Set.of(State.Open), Set.of(State.Open)
    );
    submit.submitHandler(event -> SubmitResponse.<State>builder().build());
    assertThatThrownBy(() -> submit.aboutToSubmitCallback((d, b) -> typedResponse(d.getData())))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> submit.submittedCallback((d, b) -> null))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  public void eventNameHelperSetsDescriptionWhenMissing() {
    Event<CaseData, UserRole, State> event = Event.<CaseData, UserRole, State>builder().build();
    event.name("OnlyName");
    assertThat(event.getName()).isEqualTo("OnlyName");
    assertThat(event.getDescription()).isEqualTo("OnlyName");
    event.name("Renamed");
    assertThat(event.getDescription()).isEqualTo("OnlyName");
  }


  @Test
  public void webhookUrlCallbacksWireThrough() {
    Event.EventBuilder<CaseData, UserRole, State> builder = Event.EventBuilder.builder(
        "urls", CaseData.class, new PropertyUtils(), Set.of(State.Open), Set.of(State.Submitted)
    );
    builder.aboutToStartCallback("${URL.base}/start")
        .aboutToSubmitCallback("${URL.base}/submit", 1, 2)
        .submittedCallback("${URL.base}/submitted");

    Event<CaseData, UserRole, State> event = builder.build();
    assertThat(event.getCallbackUrls()).containsKeys(
        Webhook.AboutToStart, Webhook.AboutToSubmit, Webhook.Submitted);
    assertThat(event.getRetries().get(Webhook.AboutToSubmit)).isEqualTo("1,2");
  }


  private static AboutToStartOrSubmitResponse<CaseData, State> typedResponse(CaseData data) {
    return AboutToStartOrSubmitResponse.<CaseData, State>builder().data(data).build();
  }
}
