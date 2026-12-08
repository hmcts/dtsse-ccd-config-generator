package uk.gov.hmcts.ccd.sdk.retention;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ccd.sdk.RetainAndDisposePolicy.CONFIRM_DISPOSAL_EVENT_ID;
import static uk.gov.hmcts.ccd.sdk.RetainAndDisposePolicy.DISPOSAL_EVENT_ID;
import static uk.gov.hmcts.ccd.sdk.RetainAndDisposePolicy.DISPOSAL_STATE_ID;

import feign.FeignException;
import feign.Request;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uk.gov.hmcts.reform.authorisation.generators.AuthTokenGenerator;
import uk.gov.hmcts.reform.ccd.client.CoreCaseDataApi;
import uk.gov.hmcts.reform.ccd.client.model.CaseDetails;
import uk.gov.hmcts.reform.ccd.client.model.StartEventResponse;
import uk.gov.hmcts.reform.idam.client.IdamClient;
import uk.gov.hmcts.reform.idam.client.models.UserInfo;

class CoreCaseDataRetainAndDisposeClientTest {

  private CoreCaseDataApi coreCaseDataApi;
  private AuthTokenGenerator authTokenGenerator;
  private IdamClient idamClient;
  private CoreCaseDataRetainAndDisposeClient client;
  private final RetainAndDisposeCase disposalCase = new RetainAndDisposeCase(42L, "JUR", "CASE", "Open");

  @BeforeEach
  void setUp() {
    coreCaseDataApi = mock(CoreCaseDataApi.class);
    authTokenGenerator = mock(AuthTokenGenerator.class);
    idamClient = mock(IdamClient.class);
    when(authTokenGenerator.generate()).thenReturn("s2s");
    client = new CoreCaseDataRetainAndDisposeClient(
        coreCaseDataApi, authTokenGenerator, idamClient, "system@example.com", "secret");
  }

  @Test
  void markForDisposalSubmitsEventAndRequiresDisposalState() {
    stubSystemUser();
    stubSuccessfulEvent(DISPOSAL_EVENT_ID);

    client.markForDisposal(disposalCase);

    verify(coreCaseDataApi).submitEventForCaseWorker(
        eq("Bearer token"), eq("s2s"), eq("user-1"), eq("JUR"), eq("CASE"), eq("42"),
        eq(false), any());
  }

  @Test
  void confirmDisposalRejectsInvalidStartEventResponse() {
    stubSystemUser();
    when(coreCaseDataApi.startEventForCaseWorker(
        anyString(), anyString(), anyString(), anyString(), anyString(), anyString(), eq(CONFIRM_DISPOSAL_EVENT_ID)))
        .thenReturn(StartEventResponse.builder().token(" ").caseDetails(CaseDetails.builder().build()).build());

    assertThatThrownBy(() -> client.confirmDisposal(disposalCase))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("invalid start-event response");
  }

  @Test
  void markForDisposalRejectsNullStartEventResponse() {
    stubSystemUser();
    when(coreCaseDataApi.startEventForCaseWorker(
        anyString(), anyString(), anyString(), anyString(), anyString(), anyString(), eq(DISPOSAL_EVENT_ID)))
        .thenReturn(null);

    assertThatThrownBy(() -> client.markForDisposal(disposalCase))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("invalid start-event response");
  }

  @Test
  void markForDisposalRejectsWrongResultState() {
    stubSystemUser();
    when(coreCaseDataApi.startEventForCaseWorker(
        anyString(), anyString(), anyString(), anyString(), anyString(), anyString(), eq(DISPOSAL_EVENT_ID)))
        .thenReturn(StartEventResponse.builder()
            .token("event-token")
            .caseDetails(CaseDetails.builder().data(Map.of("a", "b")).build())
            .build());
    when(coreCaseDataApi.submitEventForCaseWorker(
        anyString(), anyString(), anyString(), anyString(), anyString(), anyString(), anyBoolean(), any()))
        .thenReturn(CaseDetails.builder().state("Open").build());

    assertThatThrownBy(() -> client.markForDisposal(disposalCase))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("left case 42 in state Open");
  }

  @Test
  void markForDisposalRejectsNullSubmitResult() {
    stubSystemUser();
    when(coreCaseDataApi.startEventForCaseWorker(
        anyString(), anyString(), anyString(), anyString(), anyString(), anyString(), eq(DISPOSAL_EVENT_ID)))
        .thenReturn(StartEventResponse.builder()
            .token("event-token")
            .caseDetails(CaseDetails.builder().data(Map.of()).build())
            .build());
    when(coreCaseDataApi.submitEventForCaseWorker(
        anyString(), anyString(), anyString(), anyString(), anyString(), anyString(), anyBoolean(), any()))
        .thenReturn(null);

    assertThatThrownBy(() -> client.markForDisposal(disposalCase))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("left case 42 in state null");
  }

  @Test
  void isReadableReturnsFalseOnNotFound() {
    stubSystemUser();
    Request request = Request.create(Request.HttpMethod.GET, "/cases/42", Collections.emptyMap(),
        null, StandardCharsets.UTF_8, null);
    when(coreCaseDataApi.getCase(anyString(), anyString(), eq("42")))
        .thenThrow(new FeignException.NotFound("missing", request, null, null));

    assertThat(client.isReadable(disposalCase)).isFalse();
  }

  @Test
  void isReadableReturnsTrueWhenCaseExists() {
    stubSystemUser();
    when(coreCaseDataApi.getCase(anyString(), anyString(), eq("42")))
        .thenReturn(CaseDetails.builder().id(42L).build());

    assertThat(client.isReadable(disposalCase)).isTrue();
  }

  @Test
  void loadSystemUserRejectsEmptyAccessToken() {
    when(idamClient.getAccessToken("system@example.com", "secret")).thenReturn(" ");

    assertThatThrownBy(() -> client.isReadable(disposalCase))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("empty retain and dispose system user token");
  }

  @Test
  void loadSystemUserRejectsBlankUserId() {
    when(idamClient.getAccessToken("system@example.com", "secret")).thenReturn("Bearer token");
    when(idamClient.getUserInfo("Bearer token"))
        .thenReturn(new UserInfo("sub", " ", "name", "given", "family", java.util.List.of()));

    assertThatThrownBy(() -> client.isReadable(disposalCase))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("has no IDAM user ID");
  }

  @Test
  void loadSystemUserRejectsNullAccessToken() {
    when(idamClient.getAccessToken("system@example.com", "secret")).thenReturn(null);

    assertThatThrownBy(() -> client.markForDisposal(disposalCase))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("empty retain and dispose system user token");
  }

  private void stubSystemUser() {
    when(idamClient.getAccessToken("system@example.com", "secret")).thenReturn("Bearer token");
    when(idamClient.getUserInfo("Bearer token"))
        .thenReturn(new UserInfo("sub", "user-1", "name", "given", "family", java.util.List.of("caseworker")));
  }

  private void stubSuccessfulEvent(String eventId) {
    when(coreCaseDataApi.startEventForCaseWorker(
        anyString(), anyString(), anyString(), anyString(), anyString(), anyString(), eq(eventId)))
        .thenReturn(StartEventResponse.builder()
            .token("event-token")
            .caseDetails(CaseDetails.builder().data(Map.of("field", "value")).build())
            .build());
    when(coreCaseDataApi.submitEventForCaseWorker(
        anyString(), anyString(), anyString(), anyString(), anyString(), anyString(), anyBoolean(), any()))
        .thenReturn(CaseDetails.builder().state(DISPOSAL_STATE_ID).build());
  }
}
