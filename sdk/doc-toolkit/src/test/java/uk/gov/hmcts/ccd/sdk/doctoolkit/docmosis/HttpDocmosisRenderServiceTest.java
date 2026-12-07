package uk.gov.hmcts.ccd.sdk.doctoolkit.docmosis;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Docmosis client against a fake Docmosis server speaking em-stitching's contract. */
class HttpDocmosisRenderServiceTest {
  private static final String ACCESS_KEY = "super-secret-access-key";
  private static final String DOC = "application/msword";
  private static final String DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
  private static final String CONVERTED_TEXT = "Converted by fake Docmosis";
  private static final byte[] SOURCE_BYTES = "real office document bytes".getBytes(UTF_8);

  private final List<Recorded> requests = new CopyOnWriteArrayList<>();
  private final AtomicReference<Responder> responder = new AtomicReference<>();
  private HttpServer server;
  private URI endpoint;
  private byte[] servedPdf;
  private Path source;
  @TempDir private Path outputDir;
  @TempDir private Path sourceDir;

  @BeforeEach
  void startFakeDocmosis() throws IOException {
    servedPdf = pdfSaying(CONVERTED_TEXT);
    responder.set(exchange -> respond(exchange, 200, servedPdf));
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    com.sun.net.httpserver.HttpHandler recording = exchange -> {
      String body = new String(exchange.getRequestBody().readAllBytes(), ISO_8859_1);
      requests.add(new Recorded(exchange.getProtocol(), exchange.getRequestHeaders(), body,
          exchange.getRequestURI().getPath()));
      try {
        responder.get().respond(exchange);
      } catch (IOException | InterruptedException ignored) {
        // the client gave up (timeout scenarios); nothing to send to
      } finally {
        exchange.close();
      }
    };
    server.createContext("/rs/convert", recording);
    server.start();
    endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/rs/convert");
    source = Files.write(sourceDir.resolve("letter.docx"), SOURCE_BYTES);
  }

  @AfterEach
  void stopFakeDocmosis() {
    server.stop(0);
  }

  @Test
  void convertSpeaksTheEmStitchingMultipartContractWithTheRealMediaType() throws Exception {
    DocmosisConnection connection = DocmosisConnection.withDefaults(endpoint, ACCESS_KEY);
    assertThat(connection.toString()).contains("accessKey=<redacted>").doesNotContain(ACCESS_KEY);
    Path result = new HttpDocmosisRenderService(connection, outputDir).convertToPdf(source, "letter.docx",
        DOCX + "\r\nX-Injected: owned\r\nContent-Transfer-Encoding: base64"); // CRLF in store metadata

    assertThat(result.getParent()).isEqualTo(outputDir);
    assertThat(Files.readAllBytes(result)).isEqualTo(servedPdf);
    assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(result))).isEqualTo("rw-------");
    assertThat(requests).hasSize(1);
    Recorded request = requests.get(0);
    assertThat(request.protocol()).isEqualTo("HTTP/1.1");
    assertThat(request.headers().containsKey("Upgrade")).isFalse();
    assertThat(request.headers().containsKey("Http2-Settings")).isFalse();
    assertThat(request.headers().getFirst("Accept")).isEqualTo("application/pdf");
    assertThat(request.headers().getFirst("Content-Type")).startsWith("multipart/form-data; boundary=");
    String boundary = request.headers().getFirst("Content-Type").substring("multipart/form-data; boundary=".length());
    assertThat(request.body())
        .contains("--" + boundary + "\r\nContent-Disposition: form-data; name=\"accessKey\"\r\n\r\n"
            + ACCESS_KEY + "\r\n")
        .contains("name=\"outputName\"\r\n\r\nletter.docx.pdf\r\n")
        .contains("name=\"file\"; filename=\"letter.docx\"\r\nContent-Type: " + DOCX + "\r\n\r\n"
            + new String(SOURCE_BYTES, ISO_8859_1) + "\r\n")
        .doesNotContain("application/pdf").doesNotContain("X-Injected").doesNotContain("Content-Transfer-Encoding")
        .endsWith("--" + boundary + "--\r\n");
  }

  @Test
  void clientErrorIsNonTransientServerErrorIsTransientAndNonPdfSuccessIsTypedFailure() {
    String secretBody = "TOP-SECRET-DOCMOSIS-DIAGNOSTIC";
    HttpDocmosisRenderService service = service(Duration.ofSeconds(10), DocmosisConnection.DEFAULT_MAX_SOURCE_BYTES);
    responder.set(exchange -> respond(exchange, 400, secretBody.getBytes(UTF_8)));
    final DocmosisRenderException clientError = catchThrowableOfType(DocmosisRenderException.class,
        () -> service.convertToPdf(source, "letter.docx", DOC));
    responder.set(exchange -> respond(exchange, 500, secretBody.getBytes(UTF_8)));
    final DocmosisRenderException serverError = catchThrowableOfType(DocmosisRenderException.class,
        () -> service.convertToPdf(source, "letter.docx", DOC));
    responder.set(exchange -> {
      exchange.getResponseHeaders().set("Content-Type", "text/html");
      respond(exchange, 200, ("<html>" + secretBody + "</html>").getBytes(UTF_8));
    });
    DocmosisRenderException notPdf = catchThrowableOfType(DocmosisRenderException.class,
        () -> service.convertToPdf(source, "letter.docx", DOC));
    assertThat(clientError.isTransientFailure()).isFalse();
    assertThat(clientError.getMessage()).contains("400").contains("client error");
    assertThat(serverError.isTransientFailure()).isTrue();
    assertThat(serverError.getMessage()).contains("500").contains("server error");
    assertThat(notPdf.isTransientFailure()).isFalse();
    assertThat(notPdf.getMessage()).contains("200").contains("not a PDF").contains("text/html");
    for (DocmosisRenderException e : List.of(clientError, serverError, notPdf)) {
      assertThat(e.getMessage()).doesNotContain(secretBody).doesNotContain(ACCESS_KEY);
    }
    assertThat(requests).as("no retries: one request per call").hasSize(3);
    assertThat(outputDir).isEmptyDirectory();
  }

  /**
   * Rate limiting, a request timeout and a rejected access key say nothing about the document:
   * a later attempt can succeed, so they are transient. Other client errors are permanent.
   */
  @Test
  void busyAndRejectedCredentialResponsesAreTransient() {
    HttpDocmosisRenderService service = service(Duration.ofSeconds(10), DocmosisConnection.DEFAULT_MAX_SOURCE_BYTES);
    for (int status : List.of(401, 403, 408, 429)) {
      responder.set(exchange -> respond(exchange, status, new byte[0]));
      DocmosisRenderException failure = catchThrowableOfType(DocmosisRenderException.class,
          () -> service.convertToPdf(source, "letter.docx", DOC));
      assertThat(failure.isTransientFailure()).as("HTTP %d", status).isTrue();
      assertThat(failure.getMessage()).contains(String.valueOf(status));
    }
    responder.set(exchange -> respond(exchange, 415, new byte[0]));
    assertThat(catchThrowableOfType(DocmosisRenderException.class,
        () -> service.convertToPdf(source, "letter.docx", DOC)).isTransientFailure()).isFalse();
  }

  @Test
  void theSourceSizeCeilingIsEnforcedBeforeAnyBytesAreSent() {
    HttpDocmosisRenderService service = service(Duration.ofSeconds(5), 10);
    DocmosisRenderException exception = catchThrowableOfType(DocmosisRenderException.class,
        () -> service.convertToPdf(source, "letter.docx", DOC));
    assertThat(exception.isTransientFailure()).isFalse();
    assertThat(exception.getMessage())
        .contains("letter.docx").contains(String.valueOf(SOURCE_BYTES.length)).contains("10");
    assertThat(requests).isEmpty();
  }

  @Test
  void missingSourceFailsWhenReadingSize() {
    HttpDocmosisRenderService service = service(Duration.ofSeconds(5), DocmosisConnection.DEFAULT_MAX_SOURCE_BYTES);
    DocmosisRenderException absent = catchThrowableOfType(DocmosisRenderException.class,
        () -> service.convertToPdf(sourceDir.resolve("gone.docx"), "gone.docx", DOC));
    assertThat(absent.isTransientFailure()).isFalse();
    assertThat(absent.getMessage()).contains("Could not read the size");
  }

  @Test
  void invalidMediaTypeFallsBackToOctetStreamAndQuotesAreSanitised() throws Exception {
    Path quoted = Files.write(sourceDir.resolve("quote\".docx"), SOURCE_BYTES);
    Path result = service(Duration.ofSeconds(10), DocmosisConnection.DEFAULT_MAX_SOURCE_BYTES)
        .convertToPdf(quoted, "quote\".docx", "not a media type");
    assertThat(Files.readAllBytes(result)).isEqualTo(servedPdf);
    assertThat(requests.get(0).body())
        .contains("Content-Type: application/octet-stream")
        .contains("filename=\"quote%22.docx\"");
  }

  @Test
  void nonPdfSuccessIncludesSanitisedContentType() {
    responder.set(exchange -> {
      exchange.getResponseHeaders().set("Content-Type",
          "text/html; charset=utf-8 " + "A".repeat(80) + "\u0001");
      respond(exchange, 200, "<html>nope</html>".getBytes(UTF_8));
    });
    DocmosisRenderException failure = catchThrowableOfType(DocmosisRenderException.class,
        () -> service(Duration.ofSeconds(10), DocmosisConnection.DEFAULT_MAX_SOURCE_BYTES)
            .convertToPdf(source, "letter.docx", DOC));
    assertThat(failure.getMessage()).contains("not a PDF").contains("content-type:");
    assertThat(failure.getMessage()).doesNotContain("\u0001");
  }

  @Test
  void stallMidBodyIsBoundedByTheReadTimeoutAndConnectionFailureIsTransient() throws Exception {
    responder.set(exchange -> {
      exchange.sendResponseHeaders(200, servedPdf.length);
      OutputStream out = exchange.getResponseBody();
      out.write(servedPdf, 0, 10);
      out.flush();
      Thread.sleep(1_500); // stall mid-body, six times the read timeout, with the connection held open
      out.write(servedPdf, 10, servedPdf.length - 10);
    });
    HttpDocmosisRenderService stalled = service(Duration.ofMillis(250), DocmosisConnection.DEFAULT_MAX_SOURCE_BYTES);
    long started = System.nanoTime();
    DocmosisRenderException timeout = catchThrowableOfType(DocmosisRenderException.class,
        () -> stalled.convertToPdf(source, "letter.docx", DOC));
    assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(1));
    assertThat(timeout.isTransientFailure()).isTrue();
    assertThat(timeout.getMessage()).contains("timed out").contains("PT0.25S");

    server.stop(0); // nothing listens on the endpoint any more
    DocmosisRenderException refused = catchThrowableOfType(DocmosisRenderException.class,
        () -> stalled.convertToPdf(source, "letter.docx", DOC));
    assertThat(refused.isTransientFailure()).isTrue();
    assertThat(refused.getMessage()).contains("I/O error").doesNotContain(ACCESS_KEY);
    assertThat(outputDir).isEmptyDirectory();
  }

  @Test
  void aResponsePastTheOutputCeilingIsAbandoned() throws Exception {
    // Ceiling is max(maxSourceBytes * 4, 16MiB). Keep maxSourceBytes tiny so 16MiB is the floor.
    long ceilingFloor = 16L * 1024 * 1024;
    responder.set(exchange -> {
      exchange.sendResponseHeaders(200, ceilingFloor + 1024);
      byte[] chunk = new byte[64 * 1024];
      Arrays.fill(chunk, (byte) 'x');
      OutputStream out = exchange.getResponseBody();
      long left = ceilingFloor + 1024;
      while (left > 0) {
        int n = (int) Math.min(chunk.length, left);
        out.write(chunk, 0, n);
        left -= n;
      }
    });
    HttpDocmosisRenderService service = service(Duration.ofSeconds(30), 100);
    DocmosisRenderException failure = catchThrowableOfType(DocmosisRenderException.class,
        () -> service.convertToPdf(source, "letter.docx", DOC));
    assertThat(failure.isTransientFailure()).isFalse();
    assertThat(failure.getMessage()).contains("output ceiling");
    assertThat(outputDir).isEmptyDirectory();
  }

  @Test
  void interruptionDuringConvertIsTransient() throws Exception {
    CountDownLatch started = new CountDownLatch(1);
    responder.set(exchange -> {
      started.countDown();
      Thread.sleep(5_000);
      respond(exchange, 200, servedPdf);
    });
    HttpDocmosisRenderService service = service(Duration.ofSeconds(10), DocmosisConnection.DEFAULT_MAX_SOURCE_BYTES);
    Thread worker = new Thread(() -> {
      DocmosisRenderException failure = catchThrowableOfType(DocmosisRenderException.class,
          () -> service.convertToPdf(source, "letter.docx", DOC));
      assertThat(failure.isTransientFailure()).isTrue();
      assertThat(failure.getMessage()).contains("interrupted");
    }, "docmosis-interrupt");
    worker.start();
    assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
    worker.interrupt();
    worker.join(5_000);
    assertThat(worker.isAlive()).isFalse();
    assertThat(outputDir).isEmptyDirectory();
  }

  @Test
  void unwritableOutputDirectoryFailsBeforeCallingDocmosis() throws Exception {
    Path fileAsDir = Files.write(sourceDir.resolve("not-a-dir"), new byte[] {1});
    HttpDocmosisRenderService service = new HttpDocmosisRenderService(
        new DocmosisConnection(endpoint, ACCESS_KEY, Duration.ofSeconds(2), Duration.ofSeconds(5),
            DocmosisConnection.DEFAULT_MAX_SOURCE_BYTES), fileAsDir);
    DocmosisRenderException failure = catchThrowableOfType(DocmosisRenderException.class,
        () -> service.convertToPdf(source, "letter.docx", DOC));
    assertThat(failure.isTransientFailure()).isFalse();
    assertThat(failure.getMessage()).contains("Could not create an output file");
    assertThat(requests).isEmpty();
  }

  @Test
  void missingReadableSourceFailsWhenAddingTheFilePart() throws Exception {
    HttpDocmosisRenderService service = service(Duration.ofSeconds(5), DocmosisConnection.DEFAULT_MAX_SOURCE_BYTES);
    var addSourcePart = HttpDocmosisRenderService.class.getDeclaredMethod(
        "addSourcePart",
        Class.forName("uk.gov.hmcts.ccd.sdk.doctoolkit.docmosis.HttpDocmosisRenderService$MultipartBody"),
        Path.class, String.class, String.class);
    addSourcePart.setAccessible(true);
    var bodyCtor = Class.forName(
        "uk.gov.hmcts.ccd.sdk.doctoolkit.docmosis.HttpDocmosisRenderService$MultipartBody")
        .getDeclaredConstructor();
    bodyCtor.setAccessible(true);
    Object body = bodyCtor.newInstance();
    try {
      addSourcePart.invoke(service, body, sourceDir.resolve("missing.docx"), "missing.docx", DOC);
      throw new AssertionError("expected FileNotFoundException mapping");
    } catch (java.lang.reflect.InvocationTargetException e) {
      assertThat(e.getCause()).isInstanceOf(DocmosisRenderException.class);
      DocmosisRenderException failure = (DocmosisRenderException) e.getCause();
      assertThat(failure.isTransientFailure()).isFalse();
      assertThat(failure.getMessage()).contains("does not exist");
    }
  }

  @Test
  void boundedFileSubscriberCoversErrorAndDoneBranches() throws Exception {
    Class<?> subscriberType = Class.forName(
        "uk.gov.hmcts.ccd.sdk.doctoolkit.docmosis.HttpDocmosisRenderService$BoundedFileSubscriber");
    Path target = outputDir.resolve("bounded.pdf");
    Files.write(target, new byte[0]);
    var ctor = subscriberType.getDeclaredConstructor(Path.class, long.class);
    ctor.setAccessible(true);
    Object subscriber = ctor.newInstance(target, 32L);

    Flow.Subscription subscription = mock(Flow.Subscription.class);
    @SuppressWarnings("unchecked")
    var onSubscribe = subscriberType.getMethod("onSubscribe", Flow.Subscription.class);
    onSubscribe.invoke(subscriber, subscription);

    @SuppressWarnings("unchecked")
    var onNext = subscriberType.getMethod("onNext", List.class);
    onNext.invoke(subscriber, List.of(ByteBuffer.wrap("abcdefghijklmnop".getBytes(UTF_8))));
    // Second chunk after the ceiling trip keeps the done short-circuit warm.
    onNext.invoke(subscriber, List.of(ByteBuffer.wrap("more".getBytes(UTF_8))));

    var onError = subscriberType.getMethod("onError", Throwable.class);
    onError.invoke(subscriber, new IOException("already done"));

    Object again = ctor.newInstance(Files.write(outputDir.resolve("bounded2.pdf"), new byte[0]), 1_000L);
    onSubscribe.invoke(again, subscription);
    onNext.invoke(again, List.of(ByteBuffer.wrap("%PDF-ok".getBytes(UTF_8))));
    var onComplete = subscriberType.getMethod("onComplete");
    onComplete.invoke(again);
    onComplete.invoke(again); // done short-circuit
    onError.invoke(again, new IOException("late"));

    // onSubscribe cannot open a directory as a file.
    Path asDir = Files.createDirectory(outputDir.resolve("not-a-file"));
    Object badTarget = ctor.newInstance(asDir, 100L);
    onSubscribe.invoke(badTarget, subscription);
    verify(subscription, org.mockito.Mockito.atLeastOnce()).cancel();

    // closeQuietly with a null stream (subscribe never opened) and close failures.
    Object neverOpened = ctor.newInstance(outputDir.resolve("never.pdf"), 10L);
    onError.invoke(neverOpened, new IOException("before subscribe"));

    Object closeFails = ctor.newInstance(Files.write(outputDir.resolve("close-fail.pdf"), new byte[0]), 1_000L);
    onSubscribe.invoke(closeFails, subscription);
    var outField = subscriberType.getDeclaredField("out");
    outField.setAccessible(true);
    outField.set(closeFails, new OutputStream() {
      @Override
      public void write(int b) {
      }

      @Override
      public void close() throws IOException {
        throw new IOException("close failed");
      }
    });
    onComplete.invoke(closeFails);

    Object closeQuietlyFails = ctor.newInstance(
        Files.write(outputDir.resolve("close-quietly.pdf"), new byte[0]), 1_000L);
    onSubscribe.invoke(closeQuietlyFails, subscription);
    outField.set(closeQuietlyFails, new OutputStream() {
      @Override
      public void write(int b) {
      }

      @Override
      public void close() throws IOException {
        throw new IOException("close quietly failed");
      }
    });
    onError.invoke(closeQuietlyFails, new IOException("upstream"));
  }

  @Test
  void httpTimeoutCauseIsMappedAndDebugSuccessIsLogged() throws Exception {
    Class<?> serviceType = HttpDocmosisRenderService.class;
    var mapFailure = serviceType.getDeclaredMethod("mapExecutionFailure", String.class, String.class,
        Throwable.class);
    mapFailure.setAccessible(true);
    HttpDocmosisRenderService service = service(Duration.ofSeconds(5), DocmosisConnection.DEFAULT_MAX_SOURCE_BYTES);
    DocmosisRenderException timeout = (DocmosisRenderException) mapFailure.invoke(service,
        "convert", "letter.docx", new java.net.http.HttpTimeoutException("slow"));
    assertThat(timeout.isTransientFailure()).isTrue();
    assertThat(timeout.getMessage()).contains("timed out");

    var deleteQuietly = serviceType.getDeclaredMethod("deleteQuietly", Path.class);
    deleteQuietly.setAccessible(true);
    Path missing = outputDir.resolve("already-gone.pdf");
    deleteQuietly.invoke(null, missing);

    // Successful convert with debug logging enabled exercises the elapsed-time branch.
    ch.qos.logback.classic.Logger logger = (ch.qos.logback.classic.Logger)
        org.slf4j.LoggerFactory.getLogger(HttpDocmosisRenderService.class);
    var previous = logger.getLevel();
    logger.setLevel(ch.qos.logback.classic.Level.DEBUG);
    try {
      Path result = service.convertToPdf(source, "letter.docx", DOC);
      assertThat(Files.readAllBytes(result)).isEqualTo(servedPdf);
    } finally {
      logger.setLevel(previous);
    }
  }

  @Test
  void requirePdfIoFailureAndNonPosixTempFilesAreHandled() throws Exception {
    HttpDocmosisRenderService service = service(Duration.ofSeconds(5), DocmosisConnection.DEFAULT_MAX_SOURCE_BYTES);
    var requirePdf = HttpDocmosisRenderService.class.getDeclaredMethod(
        "requirePdf", String.class, String.class, java.net.http.HttpResponse.class, Path.class);
    requirePdf.setAccessible(true);
    Path directory = Files.createDirectory(outputDir.resolve("not-pdf-file"));
    @SuppressWarnings("unchecked")
    java.net.http.HttpResponse<Path> response = mock(java.net.http.HttpResponse.class);
    when(response.statusCode()).thenReturn(200);
    when(response.headers()).thenReturn(java.net.http.HttpHeaders.of(Map.of(), (a, b) -> true));
    try {
      requirePdf.invoke(service, "convert", "letter.docx", response, directory);
      throw new AssertionError("expected invocation failure");
    } catch (java.lang.reflect.InvocationTargetException e) {
      assertThat(e.getCause()).isInstanceOf(DocmosisRenderException.class);
      assertThat(e.getCause().getMessage()).contains("could not be verified as a PDF");
    }

    var createOutputFile = HttpDocmosisRenderService.class.getDeclaredMethod("createOutputFile");
    createOutputFile.setAccessible(true);
    try (org.mockito.MockedStatic<Files> files = org.mockito.Mockito.mockStatic(Files.class,
        org.mockito.Mockito.CALLS_REAL_METHODS)) {
      files.when(() -> Files.createTempFile(org.mockito.ArgumentMatchers.eq(outputDir),
              org.mockito.ArgumentMatchers.eq("docmosis-"),
              org.mockito.ArgumentMatchers.eq(".pdf"),
              org.mockito.ArgumentMatchers.any(java.nio.file.attribute.FileAttribute.class)))
          .thenThrow(new UnsupportedOperationException("not posix"));
      Path created = (Path) createOutputFile.invoke(service);
      assertThat(created.getFileName().toString()).startsWith("docmosis-");
    }
  }

  private HttpDocmosisRenderService service(Duration readTimeout, long maxSourceBytes) {
    return new HttpDocmosisRenderService(
        new DocmosisConnection(endpoint, ACCESS_KEY, Duration.ofSeconds(2), readTimeout, maxSourceBytes), outputDir);
  }

  private static void respond(HttpExchange exchange, int status, byte[] body) throws IOException {
    exchange.sendResponseHeaders(status, body.length);
    exchange.getResponseBody().write(body);
  }

  private static byte[] pdfSaying(String text) throws IOException {
    try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      PDPage page = new PDPage();
      document.addPage(page);
      try (PDPageContentStream content = new PDPageContentStream(document, page)) {
        content.beginText();
        content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
        content.newLineAtOffset(72, 700);
        content.showText(text);
        content.endText();
      }
      document.save(out);
      return out.toByteArray();
    }
  }

  private interface Responder {
    void respond(HttpExchange exchange) throws IOException, InterruptedException;
  }

  private record Recorded(String protocol, Headers headers, String body, String path) {
  }
}
