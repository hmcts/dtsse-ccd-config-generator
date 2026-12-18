package uk.gov.hmcts.ccd.sdk.docweave.templates;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import feign.FeignException;
import feign.Request;
import feign.Response;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import uk.gov.hmcts.reform.authorisation.exceptions.InvalidTokenException;
import uk.gov.hmcts.reform.authorisation.exceptions.ServiceException;
import uk.gov.hmcts.reform.authorisation.validators.AuthTokenValidator;
import uk.gov.hmcts.reform.idam.client.IdamClient;
import uk.gov.hmcts.reform.idam.client.models.UserInfo;

/**
 * S2S and IDAM are external services, so they are stubbed here; the repository is mocked because every
 * case below must be refused before it is reached.
 */
class DocweaveTemplateControllerTest {

  private static final UUID USER_ID = UUID.randomUUID();

  private final DocweaveTemplateRepository templates = mock(DocweaveTemplateRepository.class);
  private final AuthTokenValidator s2s = mock(AuthTokenValidator.class);
  private final StubIdamClient idam = new StubIdamClient();
  private DocweaveTemplateController controller;

  @BeforeEach
  void controller() {
    var properties = new DocweaveTemplatesAutoConfiguration.Properties();
    properties.setAllowedServices(List.of("pcs_frontend"));
    when(s2s.getServiceName("Bearer service-token")).thenReturn("pcs_frontend");
    controller = new DocweaveTemplateController(templates, idam, s2s, properties);
  }

  @Test
  void authenticatesUsersDirectlyThroughTheIdamClient() {
    when(templates.search(USER_ID, "", false)).thenReturn(List.of());

    var response = controller.search("bearer user-token", "service-token", "", "all");

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getHeaders().getCacheControl()).isEqualTo("private, no-store");
    assertThat(idam.lastToken).isEqualTo("Bearer user-token");
  }

  @Test
  void allowsAnAllowedServiceWhateverItsCase() {
    when(s2s.getServiceName("Bearer service-token")).thenReturn("PCS_FRONTEND");
    when(templates.search(USER_ID, "", true)).thenReturn(List.of());

    assertThat(controller.search("user-token", "service-token", "", "MINE").getStatusCode())
        .isEqualTo(HttpStatus.OK);
  }

  @ParameterizedTest(name = "user token [{0}], service token [{1}]")
  @CsvSource(value = {"NULL,service-token", "'',service-token", "' ',service-token", "user-token,NULL",
      "user-token,''"}, nullValues = "NULL")
  void refusesARequestWithoutBothTokens(String userToken, String serviceToken) {
    assertRefused(HttpStatus.UNAUTHORIZED, () -> controller.search(userToken, serviceToken, "", "all"));
    verifyNoInteractions(s2s);
  }

  @Test
  void refusesAnInvalidServiceToken() {
    when(s2s.getServiceName("Bearer forged")).thenThrow(new InvalidTokenException("bad signature"));

    assertRefused(HttpStatus.UNAUTHORIZED, () -> controller.search("user-token", "forged", "", "all"));
  }

  @Test
  void reportsServiceAuthenticationBeingDownAsUnavailable() {
    when(s2s.getServiceName("Bearer service-token")).thenThrow(new ServiceException("down", null));

    assertRefused(HttpStatus.SERVICE_UNAVAILABLE,
        () -> controller.search("user-token", "service-token", "", "all"));
  }

  @Test
  void forbidsAServiceThatIsNotAllowed() {
    when(s2s.getServiceName("Bearer other-token")).thenReturn("some_other_service");

    assertRefused(HttpStatus.FORBIDDEN, () -> controller.search("user-token", "other-token", "", "all"));
    assertThat(idam.lastToken).isNull();
  }

  @ParameterizedTest(name = "IDAM {0} gives {1}")
  @CsvSource({"401,UNAUTHORIZED", "403,UNAUTHORIZED", "500,SERVICE_UNAVAILABLE", "503,SERVICE_UNAVAILABLE"})
  void mapsAnIdamFailure(int idamStatus, HttpStatus expected) {
    idam.answer = () -> {
      throw FeignException.errorStatus("getUserInfo", idamResponse(idamStatus));
    };

    assertRefused(expected, () -> controller.search("user-token", "service-token", "", "all"));
  }

  @Test
  void refusesAUserWhoseIdIsNotAUuid() {
    idam.answer = () -> new UserInfo("user@example.com", "not-a-uuid", "Name", "Given", "Family", List.of());

    assertRefused(HttpStatus.UNAUTHORIZED, () -> controller.search("user-token", "service-token", "", "all"));
  }

  @Test
  void rejectsAnUnknownScope() {
    assertRefused(HttpStatus.BAD_REQUEST,
        () -> controller.search("user-token", "service-token", "", "everyone"));
  }

  @ParameterizedTest
  @CsvSource(value = {"NULL", "0", "-1"}, nullValues = "NULL")
  void rejectsAnUpdateWithoutAPositiveExpectedRevision(Long expectedRevision) {
    var request = new DocweaveTemplateController.UpdateRequest("Title", null, expectedRevision, List.of(), "");

    assertRefused(HttpStatus.BAD_REQUEST,
        () -> controller.update("user-token", "service-token", UUID.randomUUID(), request));
  }

  @ParameterizedTest
  @CsvSource({"0", "-1"})
  void rejectsADeleteWithoutAPositiveExpectedRevision(long expectedRevision) {
    assertRefused(HttpStatus.BAD_REQUEST,
        () -> controller.delete("user-token", "service-token", UUID.randomUUID(), expectedRevision));
  }

  @Test
  void anErrorKeepsItsStatusAndIsNotCached() {
    var response = controller.handleError(
        new ResponseStatusException(HttpStatus.FORBIDDEN, "Calling service is not allowed"));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(response.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL)).isEqualTo("private, no-store");
    assertThat(response.getBody()).containsEntry("message", "Calling service is not allowed");
  }

  private void assertRefused(HttpStatus status, Runnable call) {
    ResponseStatusException refused = catchThrowableOfType(ResponseStatusException.class, call::run);

    assertThat(refused).as("refused with %s", status).isNotNull();
    assertThat(refused.getStatusCode()).isEqualTo(status);
    verifyNoInteractions(templates);
  }

  private static Response idamResponse(int status) {
    Request request = Request.create(Request.HttpMethod.GET, "http://idam/o/userinfo", Map.of(), null,
        StandardCharsets.UTF_8, null);
    return Response.builder().status(status).reason("").request(request).headers(Map.of()).build();
  }

  private static class StubIdamClient extends IdamClient {
    private String lastToken;
    private Supplier<UserInfo> answer = () ->
        new UserInfo("user@example.com", USER_ID.toString(), "Name", "Given", "Family", List.of("caseworker"));

    StubIdamClient() {
      super(null, null);
    }

    @Override
    public UserInfo getUserInfo(String authorisation) {
      lastToken = authorisation;
      return answer.get();
    }
  }
}
