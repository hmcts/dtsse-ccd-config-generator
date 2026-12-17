package uk.gov.hmcts.ccd.sdk.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedCaseEvent;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.api.AfterCommit;
import uk.gov.hmcts.ccd.sdk.api.DecentralisedConfigBuilder;
import uk.gov.hmcts.ccd.sdk.api.Event;
import uk.gov.hmcts.ccd.sdk.api.EventPayload;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;
import uk.gov.hmcts.ccd.sdk.runtime.TaskListRuntime;
import uk.gov.hmcts.ccd.sdk.runtime.TaskListSession;

/**
 * Submission flow that relies on the decentralised submit handler instead of the
 * legacy about-to-submit callback sequence.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class DecentralisedSubmissionHandler implements CaseSubmissionHandler {

  private final ResolvedConfigRegistry registry;
  private final ObjectMapper mapper;
  private final CaseDataRepository caseDataRepository;
  private final ObjectProvider<TaskListRuntime> taskLists;

  @Override
  public CaseSubmissionHandlerResult apply(DecentralisedCaseEvent event, IdamService.User user) {
    log.info("[submit-handler] Creating event '{}' for case reference: {}",
        event.getEventDetails().getEventId(), event.getCaseDetails().getReference());

    var afterCommit = new AfterCommit();
    var outcome = prepareSubmitHandler(event, user, afterCommit);

    if (outcome.getErrors() != null && !outcome.getErrors().isEmpty()) {
      throw new CallbackValidationException(outcome.getErrors(), outcome.getWarnings());
    }

    var state = Optional.ofNullable(outcome.getState()).map(Object::toString);
    var securityClassification = Optional.ofNullable(outcome.getCaseSecurityClassification());

    return new CaseSubmissionHandlerResult(
        Optional.empty(),
        state,
        securityClassification,
        Optional.ofNullable(outcome.getEventMetadata()),
        Optional.ofNullable(outcome.getSignificantItem()),
        () -> {
          afterCommit.run();
          return outcome;
        });
  }

  private SubmitResponse<?> prepareSubmitHandler(DecentralisedCaseEvent event, IdamService.User user,
                                                 AfterCommit afterCommit) {
    String caseType = event.getEventDetails().getCaseType();
    String eventId = event.getEventDetails().getEventId();
    Event<?, ?, ?> eventConfig = registry.getRequiredEvent(caseType, eventId);

    if (!eventConfig.hasSubmitHandler()) {
      throw new IllegalStateException("Submit handler not configured for event %s".formatted(eventId));
    }

    Map<String, JsonNode> data = event.getCaseDetails().getData();
    long caseRef = event.getCaseDetails().getReference();

    // TODO: revisit when CCD resumes sending query params; referer header is absent at the moment.
    var urlParams = new LinkedMultiValueMap<String, String>();
    // Read under the case lock the submission already holds, so it is the state this event changes.
    Optional<String> storedState = caseDataRepository.findState(caseRef);
    Object state = storedState
        .map(stored -> mapper.convertValue(stored, registry.getRequired(caseType).getStateClass()))
        .orElse(null);

    var startAgain = registry.startAgainEvent(caseType, eventId);
    if (startAgain.isPresent()) {
      return startAgain(event, startAgain.get(), caseType, caseRef, data, afterCommit);
    }

    // An external event's handler is given its payload, never the case, so the case is not read.
    if (eventConfig.isExternal()) {
      JsonNode payloadField = data == null ? null : data.get(DecentralisedConfigBuilder.PAYLOAD_FIELD);
      Object submitted = readPayload(eventId, payloadField, eventConfig.getSubmitType());
      return eventConfig.submit(new EventPayload(caseRef, null, urlParams, afterCommit, null, state), submitted,
          user.toExternalUser());
    }

    Object domainCaseData = mapper.convertValue(data, registry.getRequired(caseType).getCaseClass());
    TaskListRuntime runtime = taskLists.getIfAvailable();
    Optional<TaskListSession> taskList = runtime == null ? Optional.empty()
        : runtime.open(caseType, eventId, caseRef, storedState.orElse(null));
    boolean completes = false;
    if (taskList.isPresent()) {
      domainCaseData = taskList.get().mergeForSubmit(domainCaseData);
      completes = taskList.get().completesEvent(domainCaseData);
      List<String> incomplete = completes ? taskList.get().incompleteErrors(domainCaseData) : List.of();
      if (!incomplete.isEmpty()) {
        return SubmitResponse.builder().errors(incomplete).build();
      }
    }
    SubmitResponse<?> response = eventConfig.submit(
        new EventPayload(caseRef, domainCaseData, urlParams, afterCommit, null, state), null, null);
    if (completes && (response.getErrors() == null || response.getErrors().isEmpty())) {
      // After the commit, so a rollback leaves the draft for the user to submit again. A store that then fails is
      // logged and not rethrown: the event is saved, and a draft left over is harmless as the next completing
      // submit starts a new draft cycle.
      TaskListSession session = taskList.get();
      afterCommit.add(() -> {
        try {
          session.discardDraft();
        } catch (RuntimeException e) {
          log.error("The event {} of case {} committed but its task list draft could not be discarded", eventId,
              caseRef, e);
        }
      });
    }
    return response;
  }

  /**
   * Answers the start again event: a Yes empties the task list event's draft once this event has committed, as a
   * completed task list event does, and a No changes nothing. Neither changes the case's state.
   */
  private SubmitResponse<?> startAgain(DecentralisedCaseEvent event, ResolvedConfigRegistry.StartAgainEvent startAgain,
                                       String caseType, long caseRef, Map<String, JsonNode> data,
                                       AfterCommit afterCommit) {
    JsonNode answer = data == null ? null : data.get(startAgain.confirmField());
    if (answer != null) {
      Map<String, JsonNode> kept = new LinkedHashMap<>(data);
      kept.remove(startAgain.confirmField());
      event.getCaseDetails().setData(kept);
    }
    TaskListRuntime runtime = taskLists.getIfAvailable();
    if (runtime != null && answer != null && "Yes".equalsIgnoreCase(answer.asText())) {
      afterCommit.add(() -> {
        try {
          runtime.resetDraft(caseRef, startAgain.taskListEventId());
        } catch (RuntimeException e) {
          log.error("The event {} of case {} committed but the task list draft of event {} could not be emptied",
              event.getEventDetails().getEventId(), caseRef, startAgain.taskListEventId(), e);
        }
      });
    }
    return SubmitResponse.defaultResponse();
  }

  /**
   * The payload field holds the payload as a JSON string. Anything else is the frontend's mistake,
   * rejected as a handler rejects a submission so the frontend gets a 422 with the reason.
   */
  private Object readPayload(String eventId, JsonNode field, Class<?> payloadType) {
    String missing = "Event %s requires a JSON string payload in %s"
        .formatted(eventId, DecentralisedConfigBuilder.PAYLOAD_FIELD);
    if (field == null || !field.isTextual() || field.asText().isBlank()) {
      throw unreadable(missing);
    }
    try {
      JsonNode tree = mapper.readTree(field.asText());
      // Checked before binding, which would read null as 0 or false for a primitive payload type.
      if (tree.isNull()) {
        throw unreadable(missing);
      }
      return mapper.treeToValue(tree, payloadType);
    } catch (JsonProcessingException | IllegalArgumentException ex) {
      throw unreadable("Event %s payload is not a valid %s".formatted(eventId, payloadType.getSimpleName()));
    }
  }

  private static CallbackValidationException unreadable(String error) {
    return new CallbackValidationException(List.of(error), List.of());
  }
}
