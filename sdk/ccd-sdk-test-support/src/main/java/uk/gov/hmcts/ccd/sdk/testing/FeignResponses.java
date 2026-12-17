package uk.gov.hmcts.ccd.sdk.testing;

import feign.Request;
import feign.Response;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;

/** Builds the Feign responses the test-support clients answer with in place of a real service. */
final class FeignResponses {

  private FeignResponses() {
  }

  static Response respond(Request request, int status, String contentType, String body) {
    return Response.builder()
        .request(request)
        .status(status)
        .reason(HttpStatus.valueOf(status).getReasonPhrase())
        .headers(Map.of("Content-Type", List.of(contentType)))
        .body(body, StandardCharsets.UTF_8)
        .build();
  }
}
