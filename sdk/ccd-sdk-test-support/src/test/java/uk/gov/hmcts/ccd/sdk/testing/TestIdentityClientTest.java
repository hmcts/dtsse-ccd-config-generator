package uk.gov.hmcts.ccd.sdk.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import feign.Client;
import feign.Request;
import feign.RequestTemplate;
import feign.Response;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TestIdentityClientTest {

  private final Client delegate = mock(Client.class);
  private final TestActors actors = new TestActors();
  private TestIdentityClient client;

  @BeforeEach
  void setUp() throws Exception {
    client = new TestIdentityClient(delegate, actors);
    when(delegate.execute(any(), any())).thenReturn(respond(request("GET", "http://x/other"), 599, "delegated"));
  }

  @Test
  void userInfoAnswersDefaultTokenRegisteredActorAndMissingAuth() throws Exception {
    Response defaults = client.execute(
        request("GET", "http://idam/o/userinfo",
            Map.of("Authorization", List.of(TestIdamService.DEFAULT_TOKEN)), null),
        options());
    assertThat(defaults.status()).isEqualTo(200);
    assertThat(body(defaults)).contains("\"uid\":\"ccd-sdk-test\"");

    String token = actors.register(ActorDetails.of("Ada", "Judge", "caseworker"));
    Response registered = client.execute(
        request("GET", "http://idam/o/userinfo", Map.of("Authorization", List.of(token)), null),
        options());
    assertThat(registered.status()).isEqualTo(200);
    assertThat(body(registered)).contains("\"given_name\":\"Ada\"");

    Response missing = client.execute(request("GET", "http://idam/o/userinfo"), options());
    assertThat(missing.status()).isEqualTo(401);
    assertThat(body(missing)).contains("invalid_token");
  }

  @Test
  void executeAnswersTokenLeaseRoleAssignmentCaseUsersAndDelegates() throws Exception {
    Response token = client.execute(request("POST", "http://idam/o/token"), options());
    assertThat(token.status()).isEqualTo(200);
    assertThat(body(token)).contains("access_token");

    Response lease = client.execute(request("POST", "http://s2s/lease"), options());
    assertThat(lease.status()).isEqualTo(200);
    assertThat(body(lease)).contains(".");

    Response roles = client.execute(
        request("GET", "http://am/am/role-assignments/actors/abc"), options());
    assertThat(roles.status()).isEqualTo(200);
    assertThat(body(roles)).contains("roleAssignmentResponse");

    Response caseUsers = client.execute(request("GET", "http://ccd/case-users"), options());
    assertThat(caseUsers.status()).isEqualTo(200);
    assertThat(body(caseUsers)).contains("case_users");

    Response other = client.execute(request("GET", "http://elsewhere/anything"), options());
    assertThat(other.status()).isEqualTo(599);
    verify(delegate).execute(any(), any());
  }

  private static Request request(String method, String url) {
    return request(method, url, Map.of(), null);
  }

  private static Request request(String method, String url,
                                 Map<String, Collection<String>> headers, byte[] body) {
    return Request.create(Request.HttpMethod.valueOf(method), url, headers, body,
        StandardCharsets.UTF_8, new RequestTemplate());
  }

  private static Request.Options options() {
    return new Request.Options();
  }

  private static Response respond(Request request, int status, String body) {
    return Response.builder()
        .request(request)
        .status(status)
        .reason("x")
        .headers(Map.of())
        .body(body, StandardCharsets.UTF_8)
        .build();
  }

  private static String body(Response response) throws Exception {
    return new String(response.body().asInputStream().readAllBytes(), StandardCharsets.UTF_8);
  }
}
