package uk.gov.hmcts.ccd.sdk.runtime;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.common.collect.Maps;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.server.ResponseStatusException;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.api.AfterCommit;
import uk.gov.hmcts.ccd.sdk.api.CaseDetails;
import uk.gov.hmcts.ccd.sdk.api.DecentralisedConfigBuilder;
import uk.gov.hmcts.ccd.sdk.api.Event;
import uk.gov.hmcts.ccd.sdk.api.EventPayload;
import uk.gov.hmcts.ccd.sdk.api.TypedPropertyGetter;
import uk.gov.hmcts.ccd.sdk.api.callback.AboutToStartOrSubmitResponse;
import uk.gov.hmcts.ccd.sdk.api.callback.MidEvent;
import uk.gov.hmcts.ccd.sdk.api.external.ClientContext;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalRejection;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalStartResponse;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalUser;
import uk.gov.hmcts.reform.ccd.client.model.CallbackRequest;
import uk.gov.hmcts.reform.ccd.client.model.SubmittedCallbackResponse;

@Slf4j
@Component
public class CcdCallbackExecutor {

  private final ResolvedConfigRegistry registry;
  private final ObjectMapper mapper;
  private final ObjectProvider<ExternalUserResolver> users;
  private final ObjectProvider<TaskListRuntime> taskLists;
  private final Map<String, JavaType> caseTypeToJavaType = Maps.newHashMap();

  public CcdCallbackExecutor(ResolvedConfigRegistry registry, ObjectMapper mapper,
                             ObjectProvider<ExternalUserResolver> users) {
    this(registry, mapper, users, null);
  }

  @Autowired
  public CcdCallbackExecutor(ResolvedConfigRegistry registry, ObjectMapper mapper,
                             ObjectProvider<ExternalUserResolver> users, ObjectProvider<TaskListRuntime> taskLists) {
    this.registry = registry;
    this.mapper = mapper;
    this.users = users;
    this.taskLists = taskLists;
    for (ResolvedCCDConfig<?, ?, ?> config : registry.getAll()) {
      this.caseTypeToJavaType.put(config.getCaseType(),
          mapper.getTypeFactory().constructParametricType(CaseDetails.class, config.getCaseClass(),
              config.getStateClass()));
    }
  }

  @SneakyThrows
  public AboutToStartOrSubmitResponse aboutToStart(CallbackRequest request, String authorisation,
                                                   String clientContext) {
    log.info("About to start event ID: {}", request.getEventId());

    var event = findCaseEvent(request);

    Optional<TaskListSession> session = taskList(request);
    if (event.hasStartHandler()) {
      Map<String, Object> data = registry.withoutTaskListFields(request.getCaseDetails().getCaseTypeId(),
          request.getCaseDetails().getData());
      // An external event's start handler loads what it needs itself, so the case is not read here.
      Object domainClass = event.isExternal() ? null
          : mapper.convertValue(data, registry.getRequired(request.getCaseDetails().getCaseTypeId()).getCaseClass());
      if (domainClass != null) {
        Object unmerged = domainClass;
        domainClass = session.map(open -> open.mergeSavedAnswers(unmerged, null)).orElse(unmerged);
      }
      ClientContext context = clientContext(clientContext);
      EventPayload payload = new EventPayload<>(
          request.getCaseDetails().getId(),
          domainClass,
          new LinkedMultiValueMap<>(),
          new AfterCommit(),
          context,
          state(request.getCaseDetails())
      );

      if (!event.isExternal()) {
        Object started = event.start(payload, null, context);
        return AboutToStartOrSubmitResponse.builder()
            .data(session.map(open -> withSummary(open, started)).orElse(started)).build();
      }
      // Only an external event's start is told who started it.
      Object response = event.start(payload, externalUser(authorisation), context);
      return switch ((ExternalStartResponse<?>) response) {
        case ExternalRejection<?> rejected ->
            AboutToStartOrSubmitResponse.builder().errors(rejected.errors()).build();
        case ExternalStartResponse.Started<?> started -> {
          // The payload rides in its own field; the case data goes back to CCD as it came.
          Map<String, Object> withPayload = data == null ? new HashMap<>() : new HashMap<>(data);
          withPayload.put(DecentralisedConfigBuilder.PAYLOAD_FIELD, mapper.writeValueAsString(started.payload()));
          yield AboutToStartOrSubmitResponse.builder().data(withPayload).build();
        }
      };
    }

    var callback = findCallback(request, Event::getAboutToStartCallback);
    CaseDetails details = convertCaseDetails(request.getCaseDetails());
    session.ifPresent(open -> details.setData(open.mergeSavedAnswers(details.getData(), null)));
    AboutToStartOrSubmitResponse response = callback.handle(details);
    if (session.isPresent() && response != null && response.getData() != null) {
      response.setData(withSummary(session.get(), response.getData()));
    }
    return response;
  }

  /**
   * The case data with the summary of the answers set in the field the summary page reads, as a JSON object since
   * the case type has no property for it. A summary that cannot be built is left out, so the user is not stopped.
   */
  private Object withSummary(TaskListSession session, Object data) {
    if (data == null || !session.hasSummary()) {
      return data;
    }
    try {
      JsonNode tree = mapper.valueToTree(data);
      if (tree instanceof ObjectNode object) {
        session.summary(data).ifPresent(html -> object.put(session.summaryField(), html));
        return object;
      }
    } catch (RuntimeException e) {
      log.warn("The summary of the answers of event {} could not be built, so it is left out", session.eventId(),
          e);
    }
    return data;
  }

  private Optional<TaskListSession> taskList(CallbackRequest request) {
    Long caseReference = request.getCaseDetails().getId();
    if (caseReference == null) {
      return Optional.empty();
    }
    TaskListRuntime runtime = taskLists == null ? null : taskLists.getIfAvailable();
    return runtime == null ? Optional.empty()
        : runtime.open(request.getCaseDetails().getCaseTypeId(), request.getEventId(), caseReference,
            request.getCaseDetails().getState());
  }

  /** The case's state as CCD sent it, null when the event is creating the case. */
  private Object state(uk.gov.hmcts.reform.ccd.client.model.CaseDetails details) {
    String state = details.getState();
    return state == null || state.isBlank() ? null
        : mapper.convertValue(state, registry.getRequired(details.getCaseTypeId()).getStateClass());
  }

  /**
   * Reads the frontend's context as whatever the start handler asks for, ignoring what it does not
   * name. The context is JSON, plain as a service's frontend sends it or base64-encoded as XUI
   * does, which may come inside square brackets; CCD passes on whichever the frontend sent.
   */
  private ClientContext clientContext(String header) {
    if (header == null || header.isBlank()) {
      return ClientContext.none();
    }
    JsonNode json = json(header);
    return ClientContext.reading(type -> {
      try {
        if (json == null) {
          throw new IllegalArgumentException("The client context is neither JSON nor base64-encoded JSON");
        }
        return mapper.readerFor(type).without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).readValue(json);
      } catch (IOException | IllegalArgumentException e) {
        // The frontend is only told the type it was not, so the reason is logged here.
        log.warn("The client context cannot be read as a {}", type.getName(), e);
        throw new IllegalArgumentException("The client context cannot be read as a " + type.getName(), e);
      }
    });
  }

  /**
   * Whatever is JSON is read as it was sent, so a JSON array keeps its brackets and a number is
   * not taken for base64. Anything else is read as base64; null if it is neither.
   */
  private JsonNode json(String header) {
    try {
      return mapper.readTree(header);
    } catch (JsonProcessingException notPlainJson) {
      String unwrapped = header.startsWith("[") && header.endsWith("]")
          ? header.substring(1, header.length() - 1) : header;
      try {
        return mapper.readTree(new String(Base64.getDecoder().decode(unwrapped), StandardCharsets.UTF_8));
      } catch (JsonProcessingException | IllegalArgumentException notBase64Json) {
        return null;
      }
    }
  }

  private ExternalUser externalUser(String authorisation) {
    ExternalUserResolver resolver = users.getIfAvailable();
    if (resolver == null) {
      throw new IllegalStateException("External events need the decentralised runtime to resolve their user");
    }
    return resolver.resolve(authorisation);
  }

  @SneakyThrows
  public AboutToStartOrSubmitResponse aboutToSubmit(CallbackRequest request) {
    log.info("About to submit event ID: {}", request.getEventId());

    String caseType = request.getCaseDetails().getCaseTypeId();
    var callback = findCallback(request, Event::getAboutToSubmitCallback);
    CaseDetails details = convertCaseDetails(request.getCaseDetails());
    CaseDetails detailsBefore = convertCaseDetails(request.getCaseDetailsBefore(), caseType);
    AboutToStartOrSubmitResponse response = callback.handle(details, detailsBefore);
    return registry.applyPostEventHooks(caseType, request.getEventId(), details, detailsBefore, response);
  }

  /**
   * Runs the case type's post-event hooks for a submission whose event has no about-to-submit
   * handler. The hooks start from a response carrying the event's own case data and no state, so
   * a hook reads the state from the case details. Callers should check
   * {@link ResolvedConfigRegistry#hasPostEventHooks(String)} first, as this converts the case data.
   */
  @SneakyThrows
  public AboutToStartOrSubmitResponse postEventHooksWithoutHandler(CallbackRequest request) {
    String caseType = request.getCaseDetails().getCaseTypeId();
    CaseDetails details = convertCaseDetails(request.getCaseDetails());
    CaseDetails detailsBefore = convertCaseDetails(request.getCaseDetailsBefore(), caseType);
    AboutToStartOrSubmitResponse response = AboutToStartOrSubmitResponse.builder()
        .data(details.getData())
        .build();
    return registry.applyPostEventHooks(caseType, request.getEventId(), details, detailsBefore, response);
  }

  @SneakyThrows
  public SubmittedCallbackResponse submitted(CallbackRequest request) {
    log.info("Submitted event ID: {}", request.getEventId());
    return findCallback(request, Event::getSubmittedCallback)
        .handle(convertCaseDetails(request.getCaseDetails()),
            convertCaseDetails(request.getCaseDetailsBefore(), request.getCaseDetails().getCaseTypeId()));
  }

  @SneakyThrows
  public AboutToStartOrSubmitResponse midEvent(CallbackRequest request, String page) {
    log.info("Mid event callback: {} for page {}", request.getEventId(), page);
    Event<?, ?, ?> event = findCaseEvent(request);
    MidEvent<?, ?> callback = event.getFields().getPagesToMidEvent().get(page);

    if (callback == null && (event.getTaskList() == null
        || !event.getFields().getPagesToMidEvent().containsKey(page))) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Handler not found for "
          + request.getEventId() + " for page " + page);
    }
    CaseDetails details = convertCaseDetails(request.getCaseDetails());
    CaseDetails detailsBefore = convertCaseDetails(request.getCaseDetailsBefore(),
        request.getCaseDetails().getCaseTypeId());
    var session = taskList(request);
    if (session.isPresent()) {
      AboutToStartOrSubmitResponse response = session.get().midEvent(page, details, detailsBefore, callback);
      boolean rejected = response.getErrors() != null && !response.getErrors().isEmpty()
          || response.getErrorMessageOverride() != null && !response.getErrorMessageOverride().isBlank();
      if (!rejected && session.get().summaryFollows(page)) {
        response.setData(withSummary(session.get(), response.getData()));
      }
      return response;
    }
    if (callback == null) {
      // A task list page with no handler of its own, outside a task list session, has nothing to do.
      return AboutToStartOrSubmitResponse.builder().data(details.getData()).build();
    }
    return callback.handle(details, detailsBefore);
  }

  private <T> T findCallback(CallbackRequest request, TypedPropertyGetter<Event<?, ?, ?>, T> getter) {
    T result = getter.get(findCaseEvent(request));
    if (result == null) {
      log.warn("No callback for event {}", request.getEventId());
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Callback not found: " + request.getEventId());
    }
    return result;
  }

  private Event<?, ?, ?> findCaseEvent(CallbackRequest request) {
    String caseType = request.getCaseDetails().getCaseTypeId();
    var config = registry.find(caseType)
        .orElseThrow(() -> {
          log.warn("No configuration found for case type {}", caseType);
          return new ResponseStatusException(HttpStatus.NOT_FOUND, "Case type not found: " + caseType);
        });

    Event<?, ?, ?> result = config.getEvents().get(request.getEventId());
    if (result == null) {
      log.warn("Unknown event {}", request.getEventId());
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Case event not found: " + request.getEventId());
    }

    return result;
  }

  CaseDetails convertCaseDetails(uk.gov.hmcts.reform.ccd.client.model.CaseDetails ccdDetails) {
    return convertCaseDetails(ccdDetails, ccdDetails.getCaseTypeId());
  }

  CaseDetails convertCaseDetails(uk.gov.hmcts.reform.ccd.client.model.CaseDetails ccdDetails,
                                 String caseType) {
    if (!caseTypeToJavaType.containsKey(caseType)) {
      log.warn("Handler not found for {}", caseType);
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Handler not found for " + caseType);
    }

    if (ccdDetails != null) {
      try {
        Map<String, Object> migratedData = registry.applyPreEventHooks(caseType,
            registry.withoutTaskListFields(caseType, ccdDetails.getData()));
        ccdDetails.setData(migratedData);
      } catch (Exception e) {
        log.error("Error running pre-event hooks", e);
      }
    }

    return mapper.convertValue(ccdDetails, caseTypeToJavaType.get(caseType));
  }
}
