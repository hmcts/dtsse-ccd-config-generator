package uk.gov.hmcts.ccd.sdk.impl.json;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.http.HttpTimeoutException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import uk.gov.hmcts.ccd.sdk.api.CaseDetails;
import uk.gov.hmcts.ccd.sdk.api.callback.AboutToStartOrSubmitResponse;
import uk.gov.hmcts.ccd.sdk.config.CcdCaseDataMapperConfiguration;
import uk.gov.hmcts.reform.ccd.client.model.SubmittedCallbackResponse;

class JsonCallbackBridgeTest {

  private final ObjectMapper mapper = new CcdCaseDataMapperConfiguration()
      .ccdCaseDataObjectMapper(new ObjectMapper().setSerializationInclusion(JsonInclude.Include.NON_EMPTY));

  @AfterEach
  void resetRequestContext() {
    RequestContextHolder.resetRequestAttributes();
  }

  @Test
  void invokesConfiguredPlaceholderCallbackLocally() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new LocalCallbackController()
    );

    Object response = bridge.invoke(
        "${ET_COS_URL}/callbacks/about-to-submit",
        Map.of("event_id", "local")
    );

    assertThat(response)
        .isInstanceOf(Map.class)
        .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
        .containsEntry("source", "local");
  }

  @Test
  void failsFastWhenCallbackUsesUnknownPlaceholder() {
    JsonCallbackBridge bridge = bridgeWith(new MockEnvironment());

    assertThatThrownBy(() -> bridge.invoke("${MISSING_URL}/callback", Map.of()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("No external callback base URL configured for JSON callback placeholder MISSING_URL");
  }

  @Test
  void acceptsConfiguredExternalPlaceholderAtValidationTime() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty(
            "decentralisation.external-callback-base-urls[CCD_DEF_AAC_URL]",
            "http://aac.example"
        )
    );

    bridge.validate("${CCD_DEF_AAC_URL}/noc/check-noc-approval");
  }

  @Test
  void validatesLocalPlaceholderCallbackWhenHandlerExists() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new LocalCallbackController(),
        new GetOnlyCallbackController()
    );

    bridge.validate("${ET_COS_URL}/callbacks/about-to-submit");
  }

  @Test
  void preservesEmptyNestedCaseDataObjectsInLocalCallbackResponse() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new LocalCallbackController()
    );
    CaseDetails<Object, Object> caseDetails = CaseDetails.builder()
        .data(new NocCaseData(null))
        .build();

    AboutToStartOrSubmitResponse response = bridge.aboutToSubmit(
        "${ET_COS_URL}/callbacks/noc-about-to-submit",
        "local"
    ).handle(caseDetails, null);

    NocCaseData responseData = (NocCaseData) response.getData();
    assertThat(responseData.changeOrganisationRequestField().OrganisationToAdd()).isNotNull();
  }

  @Test
  void mapsSignificantItemFromLocalCallbackResponse() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new LocalCallbackController()
    );
    CaseDetails<Object, Object> caseDetails = CaseDetails.builder()
        .data(Map.of())
        .build();

    AboutToStartOrSubmitResponse response = bridge.aboutToSubmit(
        "${ET_COS_URL}/callbacks/significant-item",
        "local"
    ).handle(caseDetails, null);

    assertThat(response.getSignificantItem().getType()).isEqualTo("DOCUMENT");
    assertThat(response.getSignificantItem().getDescription()).isEqualTo("Generated document");
    assertThat(response.getSignificantItem().getUrl()).isEqualTo("http://dm-store/documents/123");
  }

  @Test
  void failsFastWhenCallbackIsNeitherLocalNorAbsoluteExternalUrl() {
    JsonCallbackBridge bridge = bridgeWith(new MockEnvironment());

    assertThatThrownBy(() -> bridge.invoke("/callback", Map.of()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("No absolute external URL found for JSON callback /callback");
  }

  @Test
  void submittedAdapterInvokesLocalCallback() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new LocalCallbackController()
    );
    CaseDetails<Object, Object> caseDetails = CaseDetails.builder().data(Map.of("a", 1)).build();

    var submitted = bridge.submitted("${ET_COS_URL}/callbacks/about-to-submit", "evt");
    assertThat(submitted.handle(caseDetails, null)).isNotNull();
  }

  @Test
  void submittedMapsConfirmationFieldsFromCallbackResponse() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new LocalCallbackController()
    );
    CaseDetails<Object, Object> caseDetails = CaseDetails.builder().data(Map.of()).build();

    SubmittedCallbackResponse response = bridge.submitted(
        "${ET_COS_URL}/callbacks/submitted",
        "evt"
    ).handle(caseDetails, null);

    assertThat(response.getConfirmationHeader()).isEqualTo("# Done");
    assertThat(response.getConfirmationBody()).isEqualTo("Thanks");
  }

  @Test
  void submittedReturnsEmptyResponseWhenCallbackReturnsNull() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new LocalCallbackController()
    );
    CaseDetails<Object, Object> caseDetails = CaseDetails.builder().data(Map.of()).build();

    SubmittedCallbackResponse response = bridge.submitted(
        "${ET_COS_URL}/callbacks/returns-null",
        "evt"
    ).handle(caseDetails, null);

    assertThat(response.getConfirmationHeader()).isNull();
    assertThat(response.getConfirmationBody()).isNull();
  }

  @Test
  void aboutToSubmitKeepsExistingDataWhenCallbackOmitsData() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new LocalCallbackController()
    );
    Map<String, Object> existing = Map.of("kept", true);
    CaseDetails<Object, Object> caseDetails = CaseDetails.builder().data(existing).build();

    AboutToStartOrSubmitResponse response = bridge.aboutToSubmit(
        "${ET_COS_URL}/callbacks/about-to-submit",
        "evt"
    ).handle(caseDetails, null);

    assertThat(response.getData()).isEqualTo(existing);
  }

  @Test
  void aboutToSubmitFailsWhenCallbackReturnsNull() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new LocalCallbackController()
    );
    CaseDetails<Object, Object> caseDetails = CaseDetails.builder().data(Map.of()).build();

    assertThatThrownBy(() -> bridge.aboutToSubmit(
        "${ET_COS_URL}/callbacks/returns-null",
        "evt"
    ).handle(caseDetails, null))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("returned no response");
  }

  @Test
  void aboutToSubmitMapsFullCallbackResponseAndNullCaseData() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new LocalCallbackController()
    );
    CaseDetails<Object, Object> caseDetails = CaseDetails.builder().data(null).build();
    CaseDetails<Object, Object> before = CaseDetails.builder().data(null).build();

    AboutToStartOrSubmitResponse response = bridge.aboutToSubmit(
        "${ET_COS_URL}/callbacks/full-about-to-submit",
        "evt"
    ).handle(caseDetails, before);

    assertThat(response.getData()).isEqualTo(Map.of("updated", true));
    assertThat(response.getErrors()).containsExactly("e1");
    assertThat(response.getWarnings()).containsExactly("w1");
    assertThat(response.getState()).isEqualTo("Submitted");
    assertThat(response.getDataClassification()).containsEntry("field", "PUBLIC");
    assertThat(response.getSecurityClassification()).isEqualTo("PUBLIC");
    assertThat(response.getErrorMessageOverride()).isEqualTo("override");
  }

  @Test
  void invokesAbsoluteExternalCallbackSuccessfully() throws Exception {
    HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
    AtomicReference<String> authorization = new AtomicReference<>();
    AtomicReference<String> serviceAuthorization = new AtomicReference<>();
    server.createContext("/callback", exchange -> {
      authorization.set(exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION));
      serviceAuthorization.set(exchange.getRequestHeaders().getFirst("ServiceAuthorization"));
      byte[] body = "{\"source\":\"external\"}".getBytes();
      exchange.getResponseHeaders().add("Content-Type", "application/json");
      exchange.sendResponseHeaders(200, body.length);
      exchange.getResponseBody().write(body);
      exchange.close();
    });
    server.start();
    try {
      MockHttpServletRequest request = new MockHttpServletRequest();
      request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer external");
      request.addHeader("ServiceAuthorization", "s2s-external");
      RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

      JsonCallbackBridge bridge = bridgeWith(new MockEnvironment());
      Object response = bridge.invoke(
          "http://localhost:%s/callback".formatted(server.getAddress().getPort()),
          Map.of("event_id", "x")
      );
      assertThat(response)
          .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
          .containsEntry("source", "external");
      assertThat(authorization.get()).isEqualTo("Bearer external");
      assertThat(serviceAuthorization.get()).isEqualTo("s2s-external");
    } finally {
      server.stop(0);
    }
  }

  @Test
  void usesEmptyHeadersWhenRequestAttributesPresentButHeadersMissing() throws Exception {
    HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
    AtomicReference<Boolean> sawAuthorization = new AtomicReference<>(false);
    server.createContext("/callback", exchange -> {
      sawAuthorization.set(exchange.getRequestHeaders().containsKey(HttpHeaders.AUTHORIZATION));
      exchange.sendResponseHeaders(204, -1);
      exchange.close();
    });
    server.start();
    try {
      RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
      JsonCallbackBridge bridge = bridgeWith(new MockEnvironment());
      assertThat(bridge.invoke(
          "http://localhost:%s/callback".formatted(server.getAddress().getPort()),
          Map.of()
      )).isNull();
      assertThat(sawAuthorization.get()).isFalse();
    } finally {
      server.stop(0);
    }
  }

  @Test
  void failsWhenExternalCallbackIsInterrupted() throws Exception {
    HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
    server.createContext("/callback", exchange -> {
      try {
        Thread.sleep(2_000);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
      exchange.sendResponseHeaders(200, 0);
      exchange.close();
    });
    server.start();
    try {
      JsonCallbackBridge bridge = bridgeWith(
          new MockEnvironment().withProperty("decentralisation.external-callback-timeout", "5s")
      );
      String url = "http://localhost:%s/callback".formatted(server.getAddress().getPort());
      Thread worker = new Thread(() -> bridge.invoke(url, Map.of()));
      AtomicReference<Throwable> failure = new AtomicReference<>();
      worker.setUncaughtExceptionHandler((t, e) -> failure.set(e));
      worker.start();
      Thread.sleep(100);
      worker.interrupt();
      worker.join(3_000);
      assertThat(failure.get())
          .isInstanceOf(IllegalStateException.class)
          .hasMessageStartingWith("Interrupted invoking external JSON callback");
    } finally {
      server.stop(0);
    }
  }

  @Test
  void invokesExternalCallbackViaConfiguredPlaceholderJoiningUrlVariants() throws Exception {
    HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
    AtomicReference<String> seenPath = new AtomicReference<>();
    server.createContext("/", exchange -> {
      seenPath.set(exchange.getRequestURI().getPath());
      byte[] body = "{\"ok\":true}".getBytes();
      exchange.getResponseHeaders().add("Content-Type", "application/json");
      exchange.sendResponseHeaders(200, body.length);
      exchange.getResponseBody().write(body);
      exchange.close();
    });
    server.start();
    int port = server.getAddress().getPort();
    try {
      JsonCallbackBridge slashBase = bridgeWith(new MockEnvironment().withProperty(
          "decentralisation.external-callback-base-urls[AAC_URL]",
          "http://localhost:%s/".formatted(port)
      ));
      assertThat(slashBase.invoke("${AAC_URL}/joined", Map.of()))
          .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
          .containsEntry("ok", true);
      assertThat(seenPath.get()).isEqualTo("/joined");

      JsonCallbackBridge noSlashBase = bridgeWith(new MockEnvironment().withProperty(
          "decentralisation.external-callback-base-urls[AAC_URL]",
          "http://localhost:%s".formatted(port)
      ));
      assertThat(noSlashBase.invoke("${AAC_URL}relative", Map.of()))
          .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
          .containsEntry("ok", true);
      assertThat(seenPath.get()).isEqualTo("/relative");

      assertThat(noSlashBase.invoke("${AAC_URL}", Map.of()))
          .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
          .containsEntry("ok", true);
      assertThat(seenPath.get()).isEqualTo("/");
    } finally {
      server.stop(0);
    }
  }

  @Test
  void failsWhenExternalCallbackReturnsNonSuccessStatus() throws Exception {
    HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
    server.createContext("/callback", exchange -> {
      byte[] body = "{\"error\":\"nope\"}".getBytes();
      exchange.sendResponseHeaders(500, body.length);
      exchange.getResponseBody().write(body);
      exchange.close();
    });
    server.start();
    try {
      JsonCallbackBridge bridge = bridgeWith(new MockEnvironment());
      assertThatThrownBy(() -> bridge.invoke(
          "http://localhost:%s/callback".formatted(server.getAddress().getPort()),
          Map.of()
      ))
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("returned non-success status 500");
    } finally {
      server.stop(0);
    }
  }

  @Test
  void returnsNullWhenExternalCallbackBodyIsBlank() throws Exception {
    HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
    server.createContext("/callback", exchange -> {
      exchange.sendResponseHeaders(204, -1);
      exchange.close();
    });
    server.start();
    try {
      JsonCallbackBridge bridge = bridgeWith(new MockEnvironment());
      assertThat(bridge.invoke(
          "http://localhost:%s/callback".formatted(server.getAddress().getPort()),
          Map.of()
      )).isNull();
    } finally {
      server.stop(0);
    }
  }

  @Test
  void failsWhenExternalCallbackCannotConnect() {
    JsonCallbackBridge bridge = bridgeWith(new MockEnvironment());

    assertThatThrownBy(() -> bridge.invoke("http://127.0.0.1:1/callback", Map.of()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageStartingWith("Unable to invoke external JSON callback");
  }

  @Test
  void timesOutSlowExternalCallbackUsingConfiguredTimeout() throws Exception {
    HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
    server.createContext("/callback", exchange -> {
      try {
        Thread.sleep(1_000);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
      exchange.sendResponseHeaders(200, 0);
      exchange.close();
    });
    server.start();
    try {
      JsonCallbackBridge bridge = bridgeWith(
          new MockEnvironment().withProperty("decentralisation.external-callback-timeout", "100ms")
      );

      assertThatThrownBy(() -> bridge.invoke(
          "http://localhost:%s/callback".formatted(server.getAddress().getPort()),
          Map.of()
      ))
          .isInstanceOf(IllegalStateException.class)
          .hasMessageStartingWith("External JSON callback timed out")
          .hasCauseInstanceOf(HttpTimeoutException.class);
    } finally {
      server.stop(0);
    }
  }

  @Test
  void failsWhenExternalBaseUrlIsNotAbsolute() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty(
            "decentralisation.external-callback-base-urls[AAC_URL]",
            "/relative-base"
        )
    );

    assertThatThrownBy(() -> bridge.invoke("${AAC_URL}/callback", Map.of()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("External callback base URL for placeholder AAC_URL is not absolute");
  }

  @Test
  void failsWhenLocalHandlerIsMissing() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new LocalCallbackController()
    );

    assertThatThrownBy(() -> bridge.validate("${ET_COS_URL}/callbacks/missing"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("No local Spring POST handler found");
  }

  @Test
  void failsWhenMultipleLocalHandlersMatch() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new LocalCallbackController(),
        new DuplicateCallbackController()
    );

    assertThatThrownBy(() -> bridge.validate("${ET_COS_URL}/callbacks/about-to-submit"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Multiple local Spring POST handlers found");
  }

  @Test
  void failsWhenLocalHandlerHasUnsupportedParameter() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new UnsupportedParameterController()
    );

    assertThatThrownBy(() -> bridge.validate("${ET_COS_URL}/callbacks/unsupported-param"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Unsupported JSON callback parameter");
  }

  @Test
  void failsWhenLocalHandlerHasUnsupportedHeaderType() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new UnsupportedHeaderTypeController()
    );

    assertThatThrownBy(() -> bridge.validate("${ET_COS_URL}/callbacks/unsupported-header-type"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Unsupported JSON callback header parameter type");
  }

  @Test
  void failsWhenLocalHandlerHasBlankRequestHeaderName() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new BlankHeaderNameController()
    );

    assertThatThrownBy(() -> bridge.validate("${ET_COS_URL}/callbacks/blank-header"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("JSON callback String @RequestHeader must declare a header name");
  }

  @Test
  void invokesLocalHandlerReturningResponseEntityAndForwardsHeaders() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer token");
    request.addHeader("ServiceAuthorization", "s2s-token");
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

    MockEnvironment environment = new MockEnvironment();
    environment.setIgnoreUnresolvableNestedPlaceholders(true);
    environment.setProperty("decentralisation.local-callback-placeholder", "${ET_COS_URL}");
    JsonCallbackBridge bridge = bridgeWith(
        environment,
        new ResponseEntityCallbackController()
    );

    Object response = bridge.invoke(
        "${ET_COS_URL}/callbacks/response-entity",
        Map.of("event_id", "local")
    );

    assertThat(response)
        .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
        .containsEntry("auth", "Bearer token")
        .containsEntry("s2s", "s2s-token");
  }

  @Test
  void failsWhenLocalHandlerReturnsNonSuccessResponseEntity() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new ResponseEntityCallbackController()
    );

    assertThatThrownBy(() -> bridge.invoke(
        "${ET_COS_URL}/callbacks/response-entity-error",
        Map.of()
    ))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("returned non-success status 400");
  }

  @Test
  void wrapsCheckedExceptionsFromLocalHandler() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new ThrowingCallbackController()
    );

    assertThatThrownBy(() -> bridge.invoke("${ET_COS_URL}/callbacks/throws-checked", Map.of()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("JSON callback failed")
        .hasCauseInstanceOf(Exception.class);
  }

  @Test
  void rethrowsErrorsFromLocalHandler() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new ThrowingCallbackController()
    );

    assertThatThrownBy(() -> bridge.invoke("${ET_COS_URL}/callbacks/throws-error", Map.of()))
        .isInstanceOf(AssertionError.class)
        .hasMessage("boom");
  }

  @Test
  void rethrowsRuntimeExceptionsFromLocalHandler() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new ThrowingCallbackController()
    );

    assertThatThrownBy(() -> bridge.invoke("${ET_COS_URL}/callbacks/throws-runtime", Map.of()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("runtime");
  }

  @Test
  void normalisesLocalPlaceholderPathsWithoutLeadingSlashAndTrailingSlash() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new LocalCallbackController()
    );

    assertThat(bridge.invoke("${ET_COS_URL}callbacks/about-to-submit/", Map.of("event_id", "n")))
        .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
        .containsEntry("source", "local");
  }

  @Test
  void treatsBlankAndMalformedPlaceholdersAsExternal() {
    JsonCallbackBridge bridge = bridgeWith(new MockEnvironment());

    assertThatThrownBy(() -> bridge.invoke("", Map.of()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("No absolute external URL found for JSON callback ");

    assertThatThrownBy(() -> bridge.invoke(null, Map.of()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("No absolute external URL found for JSON callback null");

    assertThatThrownBy(() -> bridge.invoke("${}", Map.of()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("No absolute external URL found for JSON callback ${}");
  }

  @Test
  void validatesAbsoluteExternalUrlUsingNormalisedPath() {
    JsonCallbackBridge bridge = bridgeWith(new MockEnvironment());

    bridge.validate("http://callbacks.example/path/");
  }

  @Test
  void failsWhenLocalPlaceholderResolvesToRootWithoutHandler() {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new LocalCallbackController()
    );

    assertThatThrownBy(() -> bridge.validate("${ET_COS_URL}"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("No local Spring POST handler found");
  }

  @Test
  void coversDefensiveBranchesViaReflection() throws Exception {
    JsonCallbackBridge bridge = bridgeWith(
        new MockEnvironment().withProperty("decentralisation.local-callback-placeholder", "ET_COS_URL"),
        new ResponseEntityCallbackController()
    );

    var responseMap = JsonCallbackBridge.class.getDeclaredMethod("responseMap", Object.class);
    responseMap.setAccessible(true);
    assertThat(responseMap.invoke(bridge, new Object[]{null})).isEqualTo(Map.of());

    var normalise = JsonCallbackBridge.class.getDeclaredMethod("normalise", String.class);
    normalise.setAccessible(true);
    assertThat(normalise.invoke(bridge, "http://host.example/callbacks/about-to-submit/"))
        .isEqualTo("/callbacks/about-to-submit");
    assertThat(normalise.invoke(bridge, (Object) null)).isEqualTo("/");

    var headerArgument = JsonCallbackBridge.class.getDeclaredMethod(
        "headerArgument", Class.class, RequestHeader.class, HttpHeaders.class);
    headerArgument.setAccessible(true);
    RequestHeader unsupportedName = ResponseEntityCallbackController.class
        .getDeclaredMethod("unsupportedHeaderName", String.class, Map.class)
        .getParameters()[0]
        .getAnnotation(RequestHeader.class);
    assertThatThrownBy(() -> unwrap(() -> headerArgument.invoke(
        bridge, String.class, unsupportedName, new HttpHeaders())))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Unsupported JSON callback header");

    RequestHeader intHeader = ResponseEntityCallbackController.class
        .getDeclaredMethod("unsupportedHeaderType", int.class, Map.class)
        .getParameters()[0]
        .getAnnotation(RequestHeader.class);
    assertThatThrownBy(() -> unwrap(() -> headerArgument.invoke(
        bridge, int.class, intHeader, new HttpHeaders())))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Unsupported JSON callback header parameter type");

    var resolveArguments = JsonCallbackBridge.class.getDeclaredMethod(
        "resolveArguments", java.lang.reflect.Method.class, Map.class, HttpHeaders.class);
    resolveArguments.setAccessible(true);
    java.lang.reflect.Method unsupportedParam = UnsupportedParameterController.class
        .getDeclaredMethod("unsupported", String.class, Map.class);
    assertThatThrownBy(() -> unwrap(() -> resolveArguments.invoke(
        bridge, unsupportedParam, Map.of(), new HttpHeaders())))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Unsupported JSON callback parameter");

    var patterns = JsonCallbackBridge.class.getDeclaredMethod(
        "patterns", org.springframework.web.servlet.mvc.method.RequestMappingInfo.class);
    patterns.setAccessible(true);
    org.springframework.web.servlet.mvc.method.RequestMappingInfo mappingInfo =
        org.mockito.Mockito.mock(org.springframework.web.servlet.mvc.method.RequestMappingInfo.class);
    org.mockito.Mockito.when(mappingInfo.getPathPatternsCondition()).thenReturn(null);
    assertThat(patterns.invoke(bridge, mappingInfo)).isEqualTo(List.of());
  }

  private static void unwrap(ThrowingCall call) throws Throwable {
    try {
      call.run();
    } catch (java.lang.reflect.InvocationTargetException e) {
      throw e.getCause();
    }
  }

  @FunctionalInterface
  private interface ThrowingCall {
    void run() throws Exception;
  }

  private JsonCallbackBridge bridgeWith(MockEnvironment environment, Object... controllers) {
    try {
      StaticApplicationContext applicationContext = new StaticApplicationContext();
      for (int i = 0; i < controllers.length; i++) {
        applicationContext.getBeanFactory().registerSingleton("controller-" + i, controllers[i]);
      }
      applicationContext.refresh();

      RequestMappingHandlerMapping handlerMapping = new RequestMappingHandlerMapping();
      handlerMapping.setApplicationContext(applicationContext);
      handlerMapping.afterPropertiesSet();

      return new JsonCallbackBridge(
          applicationContext,
          mapper,
          handlerMapping,
          environment
      );
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  @RestController
  @RequestMapping("/callbacks")
  private static class LocalCallbackController {

    @PostMapping("/about-to-submit")
    Map<String, Object> aboutToSubmit(@RequestBody Map<String, Object> request) {
      return Map.of("source", "local", "event_id", request.get("event_id"));
    }

    @PostMapping("/submitted")
    Map<String, Object> submitted(@RequestBody Map<String, Object> request) {
      return Map.of(
          "confirmation_header", "# Done",
          "confirmation_body", "Thanks"
      );
    }

    @PostMapping("/returns-null")
    Map<String, Object> returnsNull(@RequestBody Map<String, Object> request) {
      return null;
    }

    @PostMapping("/full-about-to-submit")
    Map<String, Object> fullAboutToSubmit(@RequestBody Map<String, Object> request) {
      return Map.of(
          "data", Map.of("updated", true),
          "errors", List.of("e1"),
          "warnings", List.of("w1"),
          "state", "Submitted",
          "data_classification", Map.of("field", "PUBLIC"),
          "security_classification", "PUBLIC",
          "error_message_override", "override"
      );
    }

    @PostMapping("/noc-about-to-submit")
    NocCallbackResponse nocAboutToSubmit(@RequestBody Map<String, Object> request) {
      return new NocCallbackResponse(new NocCaseData(
          new ChangeOrganisationRequestField(new OrganisationToAdd(null))
      ));
    }

    @PostMapping("/significant-item")
    Map<String, Object> significantItem(@RequestBody Map<String, Object> request) {
      return Map.of(
          "data", Map.of(),
          "significant_item", Map.of(
              "type", "DOCUMENT",
              "description", "Generated document",
              "url", "http://dm-store/documents/123"
          )
      );
    }
  }

  @RestController
  @RequestMapping("/callbacks")
  private static class GetOnlyCallbackController {

    @org.springframework.web.bind.annotation.GetMapping("/get-only")
    Map<String, Object> getOnly() {
      return Map.of("source", "get");
    }
  }

  @RestController
  @RequestMapping("/callbacks")
  private static class DuplicateCallbackController {

    // Distinct mapping metadata so Spring accepts both registrations, while the path still collides.
    @PostMapping(path = "/about-to-submit", consumes = "text/plain")
    Map<String, Object> aboutToSubmit(@RequestBody Map<String, Object> request) {
      return Map.of("source", "duplicate");
    }
  }

  @RestController
  @RequestMapping("/callbacks")
  private static class UnsupportedParameterController {

    @PostMapping("/unsupported-param")
    Map<String, Object> unsupported(String plain, @RequestBody Map<String, Object> request) {
      return Map.of();
    }
  }

  @RestController
  @RequestMapping("/callbacks")
  private static class UnsupportedHeaderTypeController {

    @PostMapping("/unsupported-header-type")
    Map<String, Object> unsupported(
        @RequestHeader("Authorization") int authorization,
        @RequestBody Map<String, Object> request
    ) {
      return Map.of();
    }
  }

  @RestController
  @RequestMapping("/callbacks")
  private static class BlankHeaderNameController {

    @PostMapping("/blank-header")
    Map<String, Object> blankHeader(
        @RequestHeader String authorization,
        @RequestBody Map<String, Object> request
    ) {
      return Map.of();
    }
  }

  @RestController
  @RequestMapping("/callbacks")
  private static class ResponseEntityCallbackController {

    @PostMapping("/response-entity")
    ResponseEntity<Map<String, Object>> ok(
        @RequestHeader("Authorization") String authorization,
        @RequestHeader(name = "ServiceAuthorization") String serviceAuthorization,
        @RequestBody Map<String, Object> request
    ) {
      return ResponseEntity.ok(Map.of(
          "auth", authorization,
          "s2s", serviceAuthorization
      ));
    }

    @PostMapping("/response-entity-error")
    ResponseEntity<Map<String, Object>> error(@RequestBody Map<String, Object> request) {
      return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", true));
    }

    // Annotation-only helpers for reflection coverage of headerArgument defensive branches.
    @PostMapping("/unsupported-header-name-helper")
    Map<String, Object> unsupportedHeaderName(
        @RequestHeader("X-Unsupported") String header,
        @RequestBody Map<String, Object> request
    ) {
      return Map.of();
    }

    @PostMapping("/unsupported-header-type-helper")
    Map<String, Object> unsupportedHeaderType(
        @RequestHeader("Authorization") int header,
        @RequestBody Map<String, Object> request
    ) {
      return Map.of();
    }
  }

  @RestController
  @RequestMapping("/callbacks")
  private static class ThrowingCallbackController {

    @PostMapping("/throws-checked")
    Map<String, Object> throwsChecked(@RequestBody Map<String, Object> request) throws Exception {
      throw new Exception("checked");
    }

    @PostMapping("/throws-error")
    Map<String, Object> throwsError(@RequestBody Map<String, Object> request) {
      throw new AssertionError("boom");
    }

    @PostMapping("/throws-runtime")
    Map<String, Object> throwsRuntime(@RequestBody Map<String, Object> request) {
      throw new IllegalArgumentException("runtime");
    }
  }

  private record NocCallbackResponse(NocCaseData data) {
  }

  private record NocCaseData(ChangeOrganisationRequestField changeOrganisationRequestField) {
  }

  private record ChangeOrganisationRequestField(OrganisationToAdd OrganisationToAdd) {
  }

  private record OrganisationToAdd(@JsonProperty("OrganisationID") String organisationId) {
  }
}
