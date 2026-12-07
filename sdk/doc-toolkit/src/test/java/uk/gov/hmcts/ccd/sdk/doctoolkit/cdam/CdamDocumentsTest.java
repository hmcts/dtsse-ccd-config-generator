package uk.gov.hmcts.ccd.sdk.doctoolkit.cdam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import feign.FeignException;
import feign.Request;
import feign.RequestTemplate;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.AbstractResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;
import uk.gov.hmcts.ccd.sdk.doctoolkit.DocFailure;
import uk.gov.hmcts.reform.authorisation.generators.AuthTokenGenerator;
import uk.gov.hmcts.reform.ccd.document.am.feign.CaseDocumentClientApi;
import uk.gov.hmcts.reform.ccd.document.am.model.Document;
import uk.gov.hmcts.reform.ccd.document.am.model.DocumentUploadRequest;
import uk.gov.hmcts.reform.ccd.document.am.model.UploadResponse;

/** Unit coverage for fetch/store edge cases without a live CDAM. */
class CdamDocumentsTest {

  @TempDir
  Path temp;

  private CaseDocumentClientApi client;
  private AuthTokenGenerator tokens;
  private CdamDocuments documents;

  @BeforeEach
  void setUp() {
    client = mock(CaseDocumentClientApi.class);
    tokens = mock(AuthTokenGenerator.class);
    when(tokens.generate()).thenReturn("s2s");
    documents = new CdamDocuments(client, tokens, () -> "Bearer user",
        caseId -> new CaseLocator.CaseType("CT", "JUR"));
  }

  @Test
  void fetchRejectsNullBodyTooLargeBodiesAndReadFailures() throws Exception {
    UUID id = UUID.randomUUID();
    when(client.getDocumentBinary(anyString(), anyString(), eq(id)))
        .thenReturn(ResponseEntity.ok().build());
    assertThatThrownBy(() -> documents.fetch(id, temp.resolve("null.bin"), 100))
        .isInstanceOfSatisfying(CdamFetchException.class, e ->
            assertThat(e.reason()).isEqualTo(DocFailure.Reason.UNREADABLE));

    Resource huge = resource(new byte[32], null);
    when(client.getDocumentBinary(anyString(), anyString(), eq(id)))
        .thenReturn(ResponseEntity.ok().body(huge));
    assertThatThrownBy(() -> documents.fetch(id, temp.resolve("huge.bin"), 10))
        .isInstanceOfSatisfying(CdamFetchException.class, e ->
            assertThat(e.reason()).isEqualTo(DocFailure.Reason.TOO_LARGE));

    Resource broken = new AbstractResource() {
      @Override
      public String getDescription() {
        return "broken";
      }

      @Override
      public java.io.InputStream getInputStream() throws IOException {
        throw new IOException("pipe broken");
      }
    };
    when(client.getDocumentBinary(anyString(), anyString(), eq(id)))
        .thenReturn(ResponseEntity.ok().body(broken));
    assertThatThrownBy(() -> documents.fetch(id, temp.resolve("broken.bin"), 1000))
        .isInstanceOfSatisfying(CdamFetchException.class, e ->
            assertThat(e.reason()).isEqualTo(DocFailure.Reason.UNAVAILABLE));
  }

  @Test
  void fetchMapsClientErrorsAndInvalidContentTypes() throws Exception {
    UUID id = UUID.randomUUID();
    when(client.getDocumentBinary(anyString(), anyString(), eq(id)))
        .thenThrow(feign(415));
    assertThatThrownBy(() -> documents.fetch(id, temp.resolve("x.bin"), 100))
        .isInstanceOfSatisfying(CdamFetchException.class, e ->
            assertThat(e.reason()).isEqualTo(DocFailure.Reason.UNREADABLE));

    HttpHeaders headers = new HttpHeaders();
    headers.set(HttpHeaders.CONTENT_TYPE, "not a media type");
    when(client.getDocumentBinary(anyString(), anyString(), eq(id)))
        .thenReturn(ResponseEntity.ok().headers(headers).body(resource(new byte[] {1}, null)));
    CdamDocuments.Fetched fetched = documents.fetch(id, temp.resolve("typed.bin"), 100);
    assertThat(fetched.mediaType()).isNull();
    assertThat(fetched.fileName()).isEqualTo(id.toString());
  }

  @Test
  void storeUploadsPdfMultipartAndExposesPdfFileHelpers() throws Exception {
    Path pdf = Files.write(temp.resolve("out.pdf"), new byte[] {'%', 'P', 'D', 'F', '-'});
    when(client.uploadDocuments(anyString(), anyString(), any(DocumentUploadRequest.class)))
        .thenReturn(upload("http://cdam/doc/abc", "hash"));

    CdamDocuments.Stored stored = documents.store(pdf, "out.pdf", 1L, "PUBLIC");
    assertThat(stored.hashToken()).isEqualTo("hash");
    assertThat(stored.document().getFilename()).isEqualTo("out.pdf");
    assertThat(stored.document().getUrl()).isEqualTo("http://cdam/doc/abc");

    var ctor = Class.forName("uk.gov.hmcts.ccd.sdk.doctoolkit.cdam.CdamDocuments$PdfFile")
        .getDeclaredConstructors()[0];
    ctor.setAccessible(true);
    MultipartFile part = (MultipartFile) ctor.newInstance(pdf, "out.pdf");
    assertThat(part.getName()).isEqualTo("files");
    assertThat(part.getOriginalFilename()).isEqualTo("out.pdf");
    assertThat(part.getContentType()).isEqualTo("application/pdf");
    assertThat(part.isEmpty()).isFalse();
    assertThat(part.getSize()).isEqualTo(5);
    assertThat(part.getBytes()).startsWith("%PDF-".getBytes(StandardCharsets.US_ASCII));
    assertThat(part.getInputStream().readAllBytes()).hasSize(5);
    Path dest = temp.resolve("copied.pdf");
    part.transferTo(dest.toFile());
    assertThat(Files.readAllBytes(dest)).isEqualTo(Files.readAllBytes(pdf));

    MultipartFile missing = (MultipartFile) ctor.newInstance(temp.resolve("gone.pdf"), "gone.pdf");
    assertThat(missing.getSize()).isZero();
    assertThat(missing.isEmpty()).isTrue();
  }

  private static UploadResponse upload(String href, String hash) {
    Document.Link self = new Document.Link();
    self.href = href;
    Document.Link binary = new Document.Link();
    binary.href = href + "/binary";
    Document.Links links = new Document.Links();
    links.self = self;
    links.binary = binary;
    return new UploadResponse(List.of(Document.builder().hashToken(hash).links(links).build()));
  }

  private static Resource resource(byte[] bytes, String contentType) {
    return new AbstractResource() {
      @Override
      public String getDescription() {
        return "bytes";
      }

      @Override
      public java.io.InputStream getInputStream() {
        return new ByteArrayInputStream(bytes);
      }
    };
  }

  private static FeignException feign(int status) {
    Request request = Request.create(Request.HttpMethod.GET, "/", Map.of(), null,
        StandardCharsets.UTF_8, new RequestTemplate());
    return FeignException.errorStatus("getDocumentBinary",
        feign.Response.builder().status(status).reason("x").request(request)
            .headers(Collections.emptyMap()).build());
  }

  private static uk.gov.hmcts.reform.ccd.document.am.model.Document.Link link(String href) {
    uk.gov.hmcts.reform.ccd.document.am.model.Document.Link link =
        new uk.gov.hmcts.reform.ccd.document.am.model.Document.Link();
    link.href = href;
    return link;
  }
}
