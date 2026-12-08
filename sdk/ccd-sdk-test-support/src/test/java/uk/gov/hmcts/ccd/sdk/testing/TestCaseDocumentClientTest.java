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
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uk.gov.hmcts.ccd.sdk.type.Document;

class TestCaseDocumentClientTest {

  private final Client delegate = mock(Client.class);
  private final TestDocuments documents = new TestDocuments();
  private TestCaseDocumentClient client;

  @BeforeEach
  void setUp() throws Exception {
    client = new TestCaseDocumentClient(delegate, documents);
    when(delegate.execute(any(), any())).thenReturn(respond(request("GET", "http://x/"), 599, "delegated"));
  }

  @Test
  void executeDelegatesUnsupportedDocumentMethodsAndNonMultipartUploads() throws Exception {
    Document stored = documents.store("a.pdf");
    UUID id = idOf(stored);

    Response unsupported = client.execute(
        request("PUT", "http://cdam/cases/documents/" + id), options());
    assertThat(unsupported.status()).isEqualTo(599);
    verify(delegate).execute(any(), any());

    Response noBoundary = client.execute(
        request("POST", "http://cdam/cases/documents",
            Map.of("Content-Type", List.of("multipart/form-data")),
            "body".getBytes(StandardCharsets.UTF_8)),
        options());
    assertThat(noBoundary.status()).isEqualTo(599);
  }

  @Test
  void uploadRejectsStarFilenameAndAttachRejectsEmptyTokens() throws Exception {
    String boundary = "bound";
    String multipart = "--" + boundary + "\r\n"
        + "Content-Disposition: form-data; name=\"files\"; filename*=UTF-8''a.pdf\r\n"
        + "Content-Type: application/pdf\r\n\r\n"
        + "bytes\r\n"
        + "--" + boundary + "--\r\n";
    Response badFilename = client.execute(
        request("POST", "http://cdam/cases/documents",
            Map.of("Content-Type", List.of("multipart/form-data; boundary=" + boundary)),
            multipart.getBytes(StandardCharsets.ISO_8859_1)),
        options());
    assertThat(badFilename.status()).isEqualTo(400);

    Response badAttach = client.execute(
        request("PATCH", "http://cdam/cases/documents/attachToCase",
            Map.of("Content-Type", List.of("application/json")),
            "{\"caseId\":\"0\",\"documentHashTokens\":[]}".getBytes(StandardCharsets.UTF_8)),
        options());
    assertThat(badAttach.status()).isEqualTo(400);
  }

  @Test
  void patchWithNullBodyEchoesNullTtl() throws Exception {
    Document stored = documents.store("a.pdf");
    Response ttl = client.execute(
        request("PATCH", "http://cdam/cases/documents/" + idOf(stored),
            Map.of(), null),
        options());
    assertThat(ttl.status()).isEqualTo(200);
    assertThat(body(ttl)).contains("\"ttl\":null");
  }

  private static UUID idOf(Document document) {
    return UUID.fromString(document.getUrl().substring(document.getUrl().lastIndexOf('/') + 1));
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
