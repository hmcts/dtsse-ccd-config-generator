package uk.gov.hmcts.ccd.sdk.docweave.templates;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import feign.FeignException;
import feign.Request;
import feign.RequestTemplate;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.server.ResponseStatusException;
import uk.gov.hmcts.reform.authorisation.exceptions.InvalidTokenException;
import uk.gov.hmcts.reform.authorisation.exceptions.ServiceException;
import uk.gov.hmcts.reform.authorisation.validators.AuthTokenValidator;
import uk.gov.hmcts.reform.idam.client.IdamClient;
import uk.gov.hmcts.reform.idam.client.models.UserInfo;

class DocweaveTemplateControllerCoverageTest {

  private static final UUID USER = UUID.randomUUID();
  private final DocweaveTemplateRepository templates = mock(DocweaveTemplateRepository.class);
  private final AuthTokenValidator s2s = mock(AuthTokenValidator.class);
  private final IdamClient idam = mock(IdamClient.class);
  private DocweaveTemplateController controller;

  @BeforeEach
  void setUp() {
    var properties = new DocweaveTemplatesAutoConfiguration.Properties();
    properties.setAllowedServices(List.of("pcs_frontend"));
    controller = new DocweaveTemplateController(templates, idam, s2s, properties);
    when(s2s.getServiceName("Bearer service")).thenReturn("pcs_frontend");
    when(idam.getUserInfo("Bearer user")).thenReturn(
        new UserInfo("a@b.c", USER.toString(), "n", "g", "f", List.of("caseworker")));
  }

  @Test
  void coversSearchCreateUpdateDeleteAndExceptionHandlers() {
    var template = new DocweaveTemplateRepository.Template(
        UUID.randomUUID(),
        USER,
        "Title",
        JsonNodeFactory.instance.objectNode(),
        List.of("tag"),
        2L,
        Instant.parse("2024-01-01T00:00:00Z")
    );
    when(templates.search(eq(USER), anyString(), anyBoolean())).thenReturn(List.of(template));
    when(templates.create(eq(USER), any(), any(), any(), any())).thenReturn(template);
    when(templates.update(any(), eq(USER), anyLong(), any(), any(), any(), any())).thenReturn(template);

    ResponseEntity<DocweaveTemplateController.SearchResponse> mine =
        controller.search("user", "service", "q", "mine");
    assertThat(mine.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(mine.getBody().items()).hasSize(1);
    assertThat(mine.getBody().items().getFirst().ownedByCurrentUser()).isTrue();

    assertThatThrownBy(() -> controller.search("user", "service", "", "other"))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.BAD_REQUEST);

    var created = controller.create("Bearer user", "Bearer service",
        new DocweaveTemplateController.SaveRequest("t", template.content(), List.of(), "s"));
    assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);

    var updated = controller.update("user", "service", template.id(),
        new DocweaveTemplateController.UpdateRequest("t", template.content(), 2L, List.of(), "s"));
    assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);

    assertThatThrownBy(() -> controller.update("user", "service", template.id(),
        new DocweaveTemplateController.UpdateRequest("t", template.content(), 0L, List.of(), "s")))
        .isInstanceOf(ResponseStatusException.class);

    assertThat(controller.delete("user", "service", template.id(), 2L).getStatusCode())
        .isEqualTo(HttpStatus.NO_CONTENT);
    assertThatThrownBy(() -> controller.delete("user", "service", template.id(), 0L))
        .isInstanceOf(ResponseStatusException.class);

    ResponseEntity<Map<String, String>> handled = controller.handleError(
        new ResponseStatusException(HttpStatus.BAD_REQUEST, "nope"));
    assertThat(handled.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(handled.getBody()).containsEntry("message", "nope");

    assertThat(controller.handleBadRequest(
            new HttpMessageNotReadableException("bad", new MockHttpInputMessage(new byte[0])))
        .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(controller.handleBadRequest(new DataIntegrityViolationException("dup"))
        .getBody()).containsEntry("message", "Invalid template request");
    assertThat(controller.handleBadRequest(new MissingServletRequestParameterException("x", "Long"))
        .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
  }

  @Test
  void authenticateRejectsMissingTokensDisallowedServicesAndIdamFailures() {
    assertThatThrownBy(() -> controller.search(null, "service", "", "all"))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.UNAUTHORIZED);

    assertStatus(controllerWithS2s(token -> {
      throw new InvalidTokenException("bad");
    }, idam), HttpStatus.UNAUTHORIZED);

    assertStatus(controllerWithS2s(token -> {
      throw new ServiceException("down", new RuntimeException("x"));
    }, idam), HttpStatus.SERVICE_UNAVAILABLE);

    assertStatus(controllerWithS2s(token -> "other", idam), HttpStatus.FORBIDDEN);

    Request request = Request.create(Request.HttpMethod.GET, "/", Map.of(), null, StandardCharsets.UTF_8,
        new RequestTemplate());
    IdamClient unauthorized = mock(IdamClient.class);
    doThrow(new FeignException.Unauthorized("", request, null, null)).when(unauthorized).getUserInfo(any());
    assertStatus(controllerWithS2s(token -> "pcs_frontend", unauthorized), HttpStatus.UNAUTHORIZED);

    IdamClient unavailable = mock(IdamClient.class);
    doThrow(new FeignException.InternalServerError(
        "", request, "{}".getBytes(StandardCharsets.UTF_8), Collections.emptyMap()))
        .when(unavailable).getUserInfo(any());
    assertStatus(controllerWithS2s(token -> "pcs_frontend", unavailable), HttpStatus.SERVICE_UNAVAILABLE);

    IdamClient badUid = mock(IdamClient.class);
    when(badUid.getUserInfo(any())).thenReturn(new UserInfo("a", "not-a-uuid", "n", "g", "f", List.of()));
    assertStatus(controllerWithS2s(token -> "pcs_frontend", badUid), HttpStatus.UNAUTHORIZED);

    IdamClient boom = mock(IdamClient.class);
    doThrow(new RuntimeException("boom")).when(boom).getUserInfo(any());
    assertStatus(controllerWithS2s(token -> "pcs_frontend", boom), HttpStatus.SERVICE_UNAVAILABLE);

    verify(templates, org.mockito.Mockito.never()).search(any(), anyString(), anyBoolean());
  }

  private DocweaveTemplateController controllerWithS2s(
      java.util.function.Function<String, String> serviceName, IdamClient idamClient) {
    var properties = new DocweaveTemplatesAutoConfiguration.Properties();
    properties.setAllowedServices(List.of("pcs_frontend"));
    AuthTokenValidator validator = new AuthTokenValidator() {
      @Override
      public void validate(String token) {
      }

      @Override
      public void validate(String token, List<String> roles) {
      }

      @Override
      public String getServiceName(String token) {
        return serviceName.apply(token);
      }
    };
    return new DocweaveTemplateController(templates, idamClient, validator, properties);
  }

  private static void assertStatus(DocweaveTemplateController underTest, HttpStatus expected) {
    assertThatThrownBy(() -> underTest.search("user", "service", "", "all"))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(expected);
  }
}
