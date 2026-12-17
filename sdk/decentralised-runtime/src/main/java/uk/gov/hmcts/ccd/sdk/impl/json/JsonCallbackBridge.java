package uk.gov.hmcts.ccd.sdk.impl.json;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.ApplicationContext;
import org.springframework.core.MethodParameter;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpOutputMessage;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import uk.gov.hmcts.ccd.sdk.api.CaseDetails;
import uk.gov.hmcts.ccd.sdk.api.callback.AboutToStartOrSubmitResponse;
import uk.gov.hmcts.ccd.sdk.api.callback.AboutToSubmit;
import uk.gov.hmcts.ccd.sdk.api.callback.Submitted;
import uk.gov.hmcts.ccd.sdk.config.CcdCaseDataMapperConfiguration;
import uk.gov.hmcts.ccd.sdk.impl.ClientContextPassthrough;
import uk.gov.hmcts.ccd.sdk.json.JsonCallbackHandler;
import uk.gov.hmcts.reform.ccd.client.model.CallbackRequest;
import uk.gov.hmcts.reform.ccd.client.model.SignificantItem;
import uk.gov.hmcts.reform.ccd.client.model.SubmittedCallbackResponse;

@Component
@Slf4j
public class JsonCallbackBridge {

  private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {};
  private static final String SERVICE_AUTHORIZATION = "ServiceAuthorization";
  private static final String CLIENT_CONTEXT = ClientContextPassthrough.CLIENT_CONTEXT;
  private static final String LOCAL_CALLBACK_PLACEHOLDER = "decentralisation.local-callback-placeholder";
  private static final String EXTERNAL_CALLBACK_BASE_URLS = "decentralisation.external-callback-base-urls";
  private static final String EXTERNAL_CALLBACK_TIMEOUT = "decentralisation.external-callback-timeout";
  private static final Duration DEFAULT_EXTERNAL_CALLBACK_TIMEOUT = Duration.ofSeconds(30);

  private final ApplicationContext applicationContext;
  private final ObjectMapper mapper;
  private final ObjectMapper requestMapper;
  private final ObjectReader responseReader;
  private final RequestMappingHandlerAdapter handlerAdapter;
  private final HttpClient httpClient;
  private final Map<String, List<HandlerMethod>> routes;
  private final String localCallbackPlaceholder;
  private final Map<String, String> externalCallbackBaseUrls;
  private final Duration externalCallbackTimeout;

  JsonCallbackBridge(ApplicationContext applicationContext,
                     @Qualifier(CcdCaseDataMapperConfiguration.CCD_CASE_DATA_OBJECT_MAPPER)
                     ObjectMapper mapper,
                     @Qualifier("requestMappingHandlerMapping")
                     RequestMappingHandlerMapping handlerMapping,
                     @Qualifier("requestMappingHandlerAdapter")
                     RequestMappingHandlerAdapter handlerAdapter,
                     Environment environment) {
    this.applicationContext = applicationContext;
    this.handlerAdapter = handlerAdapter;
    this.mapper = mapper;
    this.requestMapper = mapper.copy()
        .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
        .setSerializationInclusion(JsonInclude.Include.ALWAYS);
    // A callback's decimals are kept as it wrote them, rather than rounded to the nearest double.
    this.responseReader = mapper.readerFor(Object.class)
        .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    this.externalCallbackTimeout = externalCallbackTimeout(environment);
    // Application Gateway rejects the h2c upgrade attempted by the default client for HTTP URLs.
    this.httpClient = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(externalCallbackTimeout)
        .build();
    this.routes = indexPostRoutes(handlerMapping);
    this.localCallbackPlaceholder = normalisePlaceholderName(
        environment.getProperty(LOCAL_CALLBACK_PLACEHOLDER, "")
    );
    this.externalCallbackBaseUrls = externalCallbackBaseUrls(environment);
  }

  public void validate(String callbackUrl) {
    if (shouldInvokeLocally(callbackUrl)) {
      if (serviceHandler(callbackUrl).isEmpty()) {
        localHandler(callbackUrl);
      }
    } else {
      externalUri(callbackUrl);
    }
  }

  @SuppressWarnings({"rawtypes", "unchecked"})
  public AboutToSubmit aboutToSubmit(String callbackUrl, String eventId) {
    return (details, detailsBefore) -> response(callbackUrl, eventId, details, detailsBefore);
  }

  @SuppressWarnings("rawtypes")
  public Submitted submitted(String callbackUrl, String eventId) {
    return (details, detailsBefore) -> {
      Object response = invoke(callbackUrl, eventId, details, detailsBefore);
      if (response == null) {
        return SubmittedCallbackResponse.builder().build();
      }
      Map<String, Object> callbackResponse = responseMap(response);
      return SubmittedCallbackResponse.builder()
          .confirmationHeader((String) callbackResponse.get("confirmation_header"))
          .confirmationBody((String) callbackResponse.get("confirmation_body"))
          .build();
    };
  }

  @SuppressWarnings("unchecked")
  private AboutToStartOrSubmitResponse response(String callbackUrl,
                                                String eventId,
                                                CaseDetails<?, ?> details,
                                                CaseDetails<?, ?> detailsBefore) {
    Object response = invoke(callbackUrl, eventId, details, detailsBefore);
    if (response == null) {
      throw new IllegalStateException("JSON callback " + callbackUrl + " returned no response");
    }
    Map<String, Object> callbackResponse = responseMap(response);
    Object data = callbackResponse.get("data");
    Object convertedData = data == null
        ? details.getData()
        : mapper.convertValue(data, dataClass(details));
    List<String> errors = (List<String>) callbackResponse.getOrDefault("errors", List.of());
    List<String> warnings = (List<String>) callbackResponse.getOrDefault("warnings", List.of());
    return AboutToStartOrSubmitResponse.builder()
        .data(convertedData)
        .errors(errors)
        .warnings(warnings)
        .state(callbackResponse.get("state"))
        .dataClassification((Map<String, Object>) callbackResponse.get("data_classification"))
        .securityClassification((String) callbackResponse.get("security_classification"))
        .errorMessageOverride((String) callbackResponse.get("error_message_override"))
        .significantItem(significantItem(callbackResponse.get("significant_item")))
        .build();
  }

  private SignificantItem significantItem(Object value) {
    return value == null ? null : mapper.convertValue(value, SignificantItem.class);
  }

  private Object invoke(String callbackUrl,
                        String eventId,
                        CaseDetails<?, ?> details,
                        CaseDetails<?, ?> detailsBefore) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("case_details", toCcdCaseDetails(details));
    payload.put("case_details_before", detailsBefore == null ? null : toCcdCaseDetails(detailsBefore));
    payload.put("event_id", eventId);

    return invoke(callbackUrl, payload);
  }

  Object invoke(String callbackUrl,
                Map<String, Object> payload) {
    if (!shouldInvokeLocally(callbackUrl)) {
      return invokeExternal(callbackUrl, payload);
    }

    HttpHeaders headers = callbackHeaders();
    Optional<JsonCallbackHandler> serviceHandler = serviceHandler(callbackUrl);
    if (serviceHandler.isPresent()) {
      CallbackRequest request = requestMapper.convertValue(payload, CallbackRequest.class);
      return body(callbackUrl, serviceHandler.get().handle(normalise(callbackUrl), request, headers));
    }

    HandlerMethod handler = localHandler(callbackUrl);
    Object bean = resolveBean(handler);
    Method method = handler.getMethod();
    Object[] args = resolveArguments(method, payload, headers);
    try {
      return body(callbackUrl, method.invoke(bean, args));
    } catch (IllegalAccessException e) {
      throw new IllegalStateException("Unable to invoke JSON callback " + callbackUrl, e);
    } catch (InvocationTargetException e) {
      Throwable target = e.getTargetException();
      if (target instanceof RuntimeException runtimeException) {
        throw runtimeException;
      }
      if (target instanceof Error error) {
        throw error;
      }
      throw new IllegalStateException("JSON callback failed " + callbackUrl, target);
    }
  }

  /**
   * Returns a local callback's response as CCD would read it had the callback been called over HTTP.
   *
   * <p>Over HTTP the application's own Spring MVC message converters write the response, so its ObjectMapper
   * settings, such as leaving out empty values, decide which fields CCD receives and stores. Converting the
   * returned object with this bridge's mapper instead would store values the application never sends. So the
   * response is written with the converter Spring MVC would pick, and read back as an external callback's is.
   */
  private Object asSentOverHttp(String callbackUrl, Object body) {
    if (body == null) {
      return null;
    }
    for (HttpMessageConverter<?> converter : handlerAdapter.getMessageConverters()) {
      if (converter.canWrite(body.getClass(), MediaType.APPLICATION_JSON)) {
        return written(callbackUrl, body, converter);
      }
    }
    throw new IllegalStateException("No HTTP message converter can write the response of JSON callback "
        + callbackUrl);
  }

  @SuppressWarnings("unchecked")
  private Object written(String callbackUrl, Object body, HttpMessageConverter<?> converter) {
    BufferedOutputMessage message = new BufferedOutputMessage();
    try {
      ((HttpMessageConverter<Object>) converter).write(body, MediaType.APPLICATION_JSON, message);
      return read(message.body.toByteArray());
    } catch (IOException e) {
      throw new IllegalStateException("Unable to read the response of JSON callback " + callbackUrl, e);
    }
  }

  /**
   * Reads a callback's response body, local or external: decimals as the callback wrote them, and an empty body as
   * no response.
   */
  private Object read(byte[] json) throws IOException {
    for (byte b : json) {
      if (!Character.isWhitespace(b)) {
        return responseReader.readValue(json);
      }
    }
    return null;
  }

  private Map<String, List<HandlerMethod>> indexPostRoutes(RequestMappingHandlerMapping handlerMapping) {
    Map<String, List<HandlerMethod>> indexed = new LinkedHashMap<>();
    for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
      RequestMappingInfo info = entry.getKey();
      if (!info.getMethodsCondition().getMethods().isEmpty()
          && !info.getMethodsCondition().getMethods().contains(RequestMethod.POST)) {
        continue;
      }

      for (String pattern : patterns(info)) {
        String path = normalise(pattern);
        indexed.computeIfAbsent(path, ignored -> new ArrayList<>()).add(entry.getValue());
      }
    }
    return Map.copyOf(indexed);
  }

  private HandlerMethod localHandler(String callbackUrl) {
    List<HandlerMethod> handlers = routes.get(normalise(callbackUrl));
    if (handlers == null || handlers.isEmpty()) {
      throw new IllegalStateException("No local Spring POST handler found for JSON callback " + callbackUrl);
    }
    if (handlers.size() > 1) {
      throw new IllegalStateException("Multiple local Spring POST handlers found for JSON callback " + callbackUrl);
    }

    HandlerMethod handler = handlers.getFirst();
    validateSupported(handler);
    return handler;
  }

  /**
   * A service's own handler takes precedence over resolving the callback to a controller method by its path.
   * Looked up per call because the handlers are application beans, created after this bridge.
   */
  private Optional<JsonCallbackHandler> serviceHandler(String callbackUrl) {
    String path = normalise(callbackUrl);
    List<JsonCallbackHandler> handlers = applicationContext.getBeanProvider(JsonCallbackHandler.class)
        .orderedStream()
        .filter(handler -> handler.handles(path))
        .toList();
    if (handlers.size() > 1) {
      throw new IllegalStateException("Multiple JsonCallbackHandlers handle JSON callback " + callbackUrl);
    }
    return handlers.stream().findFirst();
  }

  private Object body(String callbackUrl, Object result) {
    if (result instanceof ResponseEntity<?> response) {
      assertSuccessfulResponse(callbackUrl, response.getStatusCode());
      ClientContextPassthrough.returned(response.getHeaders().getFirst(CLIENT_CONTEXT));
      return asSentOverHttp(callbackUrl, response.getBody());
    }
    return asSentOverHttp(callbackUrl, result);
  }

  private void validateSupported(HandlerMethod handler) {
    Method method = handler.getMethod();
    for (int i = 0; i < method.getParameterCount(); i++) {
      MethodParameter parameter = new MethodParameter(method, i);
      if (parameter.hasParameterAnnotation(RequestBody.class)) {
        continue;
      }

      RequestHeader requestHeader = parameter.getParameterAnnotation(RequestHeader.class);
      if (requestHeader != null) {
        validateHeader(parameter.getParameterType(), requestHeader);
        continue;
      }

      throw new IllegalStateException(
          "Unsupported JSON callback parameter %s on %s".formatted(parameter.getParameter(), method));
    }
  }

  private void validateHeader(Class<?> parameterType, RequestHeader requestHeader) {
    if (String.class.equals(parameterType) && isSupportedHeader(headerName(requestHeader))) {
      return;
    }
    throw new IllegalStateException("Unsupported JSON callback header parameter type " + parameterType.getName());
  }

  private List<String> patterns(RequestMappingInfo info) {
    if (info.getPathPatternsCondition() != null) {
      return new ArrayList<>(info.getPathPatternsCondition().getPatternValues());
    }
    return List.of();
  }

  private Object resolveBean(HandlerMethod handler) {
    Object bean = handler.getBean();
    return bean instanceof String beanName ? applicationContext.getBean(beanName) : bean;
  }

  @SneakyThrows
  private Object[] resolveArguments(Method method, Map<String, Object> payload, HttpHeaders headers) {
    Object[] args = new Object[method.getParameterCount()];
    for (int i = 0; i < args.length; i++) {
      MethodParameter parameter = new MethodParameter(method, i);
      RequestBody requestBody = parameter.getParameterAnnotation(RequestBody.class);
      if (requestBody != null) {
        byte[] jsonPayload = requestMapper.writeValueAsBytes(payload);
        args[i] = requestMapper.readValue(jsonPayload, parameter.getParameterType());
        continue;
      }

      RequestHeader requestHeader = parameter.getParameterAnnotation(RequestHeader.class);
      if (requestHeader != null) {
        args[i] = headerArgument(parameter.getParameterType(), requestHeader, headers);
        continue;
      }

      throw new IllegalStateException(
          "Unsupported JSON callback parameter %s on %s".formatted(parameter.getParameter(), method));
    }
    return args;
  }

  private Object headerArgument(Class<?> parameterType, RequestHeader requestHeader, HttpHeaders headers) {
    if (String.class.equals(parameterType)) {
      String headerName = headerName(requestHeader);
      if (isSupportedHeader(headerName)) {
        return headers.getFirst(headerName);
      }
      throw new IllegalStateException("Unsupported JSON callback header " + headerName);
    }
    throw new IllegalStateException("Unsupported JSON callback header parameter type " + parameterType.getName());
  }

  private HttpHeaders callbackHeaders() {
    HttpHeaders headers = new HttpHeaders();
    headers.set(HttpHeaders.AUTHORIZATION, currentRequestHeader(HttpHeaders.AUTHORIZATION));
    headers.set(SERVICE_AUTHORIZATION, currentRequestHeader(SERVICE_AUTHORIZATION));
    ClientContextPassthrough.current().ifPresent(clientContext -> headers.set(CLIENT_CONTEXT, clientContext));
    return headers;
  }

  private String currentRequestHeader(String name) {
    if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes servletAttributes) {
      HttpServletRequest request = servletAttributes.getRequest();
      String value = request.getHeader(name);
      return value == null ? "" : value;
    }
    return "";
  }

  private void assertSuccessfulResponse(String callbackUrl, HttpStatusCode statusCode) {
    if (!statusCode.is2xxSuccessful()) {
      throw new IllegalStateException(
          "JSON callback %s returned non-success status %s".formatted(callbackUrl, statusCode.value()));
    }
  }

  private boolean isSupportedHeader(String name) {
    return "authorization".equalsIgnoreCase(name)
        || "serviceauthorization".equalsIgnoreCase(name)
        || CLIENT_CONTEXT.equalsIgnoreCase(name);
  }

  private String headerName(RequestHeader requestHeader) {
    String name = !requestHeader.name().isBlank() ? requestHeader.name() : requestHeader.value();
    if (name.isBlank()) {
      throw new IllegalStateException("JSON callback String @RequestHeader must declare a header name");
    }
    return name;
  }

  private Object invokeExternal(String callbackUrl, Map<String, Object> payload) {
    URI uri = externalUri(callbackUrl);
    HttpHeaders headers = callbackHeaders();
    try {
      HttpResponse<byte[]> response = httpClient.send(
          externalRequest(uri, payload, headers),
          HttpResponse.BodyHandlers.ofByteArray()
      );
      assertSuccessfulResponse(callbackUrl, HttpStatusCode.valueOf(response.statusCode()));
      response.headers().firstValue(CLIENT_CONTEXT).ifPresent(ClientContextPassthrough::returned);
      return read(response.body());
    } catch (HttpTimeoutException e) {
      log.warn("External JSON callback timed out after {}: {}", externalCallbackTimeout, callbackUrl);
      throw new IllegalStateException("External JSON callback timed out " + callbackUrl, e);
    } catch (IOException e) {
      throw new IllegalStateException("Unable to invoke external JSON callback " + callbackUrl, e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Interrupted invoking external JSON callback " + callbackUrl, e);
    }
  }

  private HttpRequest externalRequest(URI uri, Map<String, Object> payload, HttpHeaders headers) throws IOException {
    HttpRequest.Builder request = HttpRequest.newBuilder(uri)
        .timeout(externalCallbackTimeout)
        .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
        .POST(HttpRequest.BodyPublishers.ofByteArray(requestMapper.writeValueAsBytes(payload)));
    copyHeader(request, headers, HttpHeaders.AUTHORIZATION);
    copyHeader(request, headers, SERVICE_AUTHORIZATION);
    copyHeader(request, headers, CLIENT_CONTEXT);
    return request.build();
  }

  private void copyHeader(HttpRequest.Builder request, HttpHeaders headers, String name) {
    String value = headers.getFirst(name);
    if (value != null && !value.isBlank()) {
      request.header(name, value);
    }
  }

  private URI externalUri(String callbackUrl) {
    Optional<URI> absoluteUri = absoluteUri(callbackUrl);
    if (absoluteUri.isPresent()) {
      return absoluteUri.get();
    }

    Placeholder placeholder = placeholder(callbackUrl)
        .orElseThrow(() -> new IllegalStateException("No absolute external URL found for JSON callback "
            + callbackUrl));
    String baseUrl = externalCallbackBaseUrls.get(placeholder.name());
    if (baseUrl == null || baseUrl.isBlank()) {
      throw new IllegalStateException(
          "No external callback base URL configured for JSON callback placeholder " + placeholder.name());
    }
    return absoluteUri(joinUrl(baseUrl.trim(), placeholder.path()))
        .orElseThrow(() -> new IllegalStateException(
            "External callback base URL for placeholder " + placeholder.name() + " is not absolute"));
  }

  private String joinUrl(String baseUrl, String path) {
    if (path == null || path.isBlank()) {
      return baseUrl;
    }
    if (baseUrl.endsWith("/") && path.startsWith("/")) {
      return baseUrl + path.substring(1);
    }
    if (!baseUrl.endsWith("/") && !path.startsWith("/")) {
      return baseUrl + "/" + path;
    }
    return baseUrl + path;
  }

  private String normalise(String callbackUrl) {
    String path = callbackUrl == null ? "" : callbackUrl.trim();
    Optional<URI> absoluteUri = absoluteUri(path);
    if (absoluteUri.isPresent()) {
      path = absoluteUri.get().getPath();
    } else {
      Optional<Placeholder> placeholder = placeholder(path);
      if (placeholder.isPresent()) {
        path = placeholder.get().path();
      }
    }

    if (path.isBlank()) {
      return "/";
    }
    if (!path.startsWith("/")) {
      path = "/" + path;
    }
    path = path.replaceAll("/{2,}", "/");

    if (path.length() > 1 && path.endsWith("/")) {
      return path.substring(0, path.length() - 1);
    }
    return path;
  }

  private Optional<Placeholder> placeholder(String callbackUrl) {
    if (callbackUrl == null || !callbackUrl.startsWith("${")) {
      return Optional.empty();
    }
    int placeholderEnd = callbackUrl.indexOf('}');
    if (placeholderEnd <= 2) {
      return Optional.empty();
    }
    return Optional.of(new Placeholder(
        callbackUrl.substring(2, placeholderEnd),
        callbackUrl.substring(placeholderEnd + 1)
    ));
  }

  private boolean shouldInvokeLocally(String callbackUrl) {
    if (callbackUrl == null || callbackUrl.isBlank()) {
      return false;
    }

    return placeholder(callbackUrl)
        .map(placeholder -> placeholder.name().equals(localCallbackPlaceholder))
        .orElse(false);
  }

  private String normalisePlaceholderName(String value) {
    return placeholder(value)
        .map(Placeholder::name)
        .orElse(value == null ? "" : value.trim());
  }

  private Map<String, String> externalCallbackBaseUrls(Environment environment) {
    Map<String, String> values = Binder.get(environment)
        .bind(EXTERNAL_CALLBACK_BASE_URLS, Bindable.mapOf(String.class, String.class))
        .orElse(Map.of());
    return Map.copyOf(values);
  }

  private Duration externalCallbackTimeout(Environment environment) {
    return Binder.get(environment)
        .bind(EXTERNAL_CALLBACK_TIMEOUT, Bindable.of(Duration.class))
        .orElse(DEFAULT_EXTERNAL_CALLBACK_TIMEOUT);
  }

  private Optional<URI> absoluteUri(String value) {
    if (value == null) {
      return Optional.empty();
    }
    try {
      URI uri = new URI(value);
      return uri.isAbsolute() ? Optional.of(uri) : Optional.empty();
    } catch (URISyntaxException e) {
      return Optional.empty();
    }
  }

  private Map<String, Object> toCcdCaseDetails(CaseDetails<?, ?> details) {
    JsonNode node = mapper.valueToTree(details);
    Map<String, Object> callbackDetails = mapper.convertValue(
        node,
        mapper.getTypeFactory().constructMapType(Map.class, String.class, Object.class)
    );
    Object caseData = details.getData() == null ? Map.of() : mapper.convertValue(details.getData(), Object.class);
    callbackDetails.put("data", caseData);
    callbackDetails.put("case_data", caseData);
    return callbackDetails;
  }

  private Class<?> dataClass(CaseDetails<?, ?> details) {
    return details.getData() == null ? Map.class : details.getData().getClass();
  }

  private Map<String, Object> responseMap(Object response) {
    return response == null ? Map.of() : mapper.convertValue(response, MAP);
  }

  private record Placeholder(String name, String path) {
  }

  private static final class BufferedOutputMessage implements HttpOutputMessage {
    private final HttpHeaders headers = new HttpHeaders();
    private final ByteArrayOutputStream body = new ByteArrayOutputStream();

    @Override
    public OutputStream getBody() {
      return body;
    }

    @Override
    public HttpHeaders getHeaders() {
      return headers;
    }
  }
}
