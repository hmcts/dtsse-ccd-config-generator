package uk.gov.hmcts.ccd.sdk.impl;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import uk.gov.hmcts.ccd.data.casedetails.SecurityClassification;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedCaseDetails;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedCaseEvent;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedSubmitEventResponse;
import uk.gov.hmcts.ccd.domain.model.callbacks.AfterSubmitCallbackResponse;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.api.EventMetadata;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;

@Slf4j
@Service
@RequiredArgsConstructor
public class CaseSubmissionService {

  private final ResolvedConfigRegistry resolvedConfigRegistry;
  private final DecentralisedSubmissionHandler submitHandler;
  private final LegacyCallbackSubmissionHandler legacyHandler;
  private final IdamService idam;
  private final CaseEventTransactionCoordinator transactionCoordinator;
  private final CaseDataRepository caseDataRepository;

  // Never inside a caller's transaction, so the response supplier, and the work handlers register
  // to run after the commit, run once the event has committed.
  @Transactional(propagation = Propagation.NEVER)
  public DecentralisedSubmitEventResponse submit(DecentralisedCaseEvent event,
                                                 String authorisation,
                                                 UUID idempotencyKey) {
    var eventConfig = getEventConfig(event);
    var user = idam.retrieveUser(authorisation);
    var handler = eventConfig.hasSubmitHandler() ? submitHandler : legacyHandler;
    // Creation events have no pre-state or start revision to check.
    var startRevision = !eventConfig.isConcurrent() && event.getCaseDetailsBefore() != null
        ? Objects.requireNonNull(event.getStartRevision(), "Non-concurrent event requires a start revision")
        : null;

    try {
      var transactionResult =
          transactionCoordinator.execute(
              event.getCaseDetails().getReference(),
              idempotencyKey,
              startRevision,
              () -> prepareSubmission(event, user, handler)
          );

      if (transactionResult.replayed()) {
        caseDataRepository.clientContextAtEvent(transactionResult.eventId())
            .ifPresent(ClientContextPassthrough::replayed);
        return replayIdempotentRequest(
            event.getCaseDetails().getReference(),
            transactionResult.eventId()
        );
      }

      var created = transactionResult.created().orElseThrow();
      // The transaction saved the context as it stood before the submitted callback.
      var savedWithEvent = ClientContextPassthrough.returned();
      var response = buildSuccessResponse(new SubmissionOutcome(created.savedCase(), created.result()));
      // The submitted callback has run, so the context is final. Keep it for a replay if the callback changed it.
      ClientContextPassthrough.returned()
          .filter(clientContext -> !savedWithEvent.equals(Optional.of(clientContext)))
          .ifPresent(clientContext -> saveClientContext(transactionResult.eventId(), clientContext));
      return response;

    } catch (CallbackValidationException e) {
      var response = new DecentralisedSubmitEventResponse();
      response.setErrors(e.getErrors());
      response.setWarnings(e.getWarnings());
      return response;
    }
  }

  private CaseEventTransactionCoordinator.CaseEventWrite<Supplier<SubmitResponse<?>>> prepareSubmission(
      DecentralisedCaseEvent event,
      IdamService.User user,
      CaseSubmissionHandler handler
  ) {
    var handlerResult = handler.apply(event, user);
    applyHandlerChanges(event, handlerResult);

    return new CaseEventTransactionCoordinator.CaseEventWrite<>(
        event,
        user,
        handlerResult.dataUpdate(),
        handlerResult.significantItem(),
        handlerResult.responseSupplier()
    );
  }

  /**
   * Builds the final HTTP response DTO from a successful transaction outcome.
   */
  private DecentralisedSubmitEventResponse buildSuccessResponse(SubmissionOutcome outcome) {
    DecentralisedSubmitEventResponse response = new DecentralisedSubmitEventResponse();
    SubmitResponse<?> handlerResponse = outcome.responseSupplier().get();

    response.setCaseDetails(outcome.savedCaseDetails());
    response.setErrors(handlerResponse.getErrors());
    response.setWarnings(handlerResponse.getWarnings());

    AfterSubmitCallbackResponse afterSubmit = new AfterSubmitCallbackResponse();
    afterSubmit.setConfirmationHeader(handlerResponse.getConfirmationHeader());
    afterSubmit.setConfirmationBody(handlerResponse.getConfirmationBody());
    ResponseEntity<AfterSubmitCallbackResponse> entity = ResponseEntity.ok(afterSubmit);
    response.getCaseDetails().getCaseDetails().setAfterSubmitCallbackResponseEntity(entity);

    return response;
  }

  private void saveClientContext(long eventId, String clientContext) {
    try {
      caseDataRepository.saveClientContext(eventId, clientContext);
    } catch (RuntimeException e) {
      // The event is committed; failing now would only make CCD retry it. A replay then returns the context as it
      // stood before the submitted callback.
      log.error("Could not save the Client-Context of case event {}", eventId, e);
    }
  }

  /**
   * Handles replaying a previous event in case of an idempotency hit.
   */
  private DecentralisedSubmitEventResponse replayIdempotentRequest(long caseReference, long eventId) {
    var details = caseDataRepository.caseDetailsAtEvent(caseReference, eventId);
    var response = new DecentralisedSubmitEventResponse();
    response.setCaseDetails(details);
    return response;
  }

  private void applyHandlerChanges(DecentralisedCaseEvent event,
                                   CaseSubmissionHandler.CaseSubmissionHandlerResult handlerResult) {
    handlerResult.state().ifPresent(event.getCaseDetails()::setState);
    handlerResult.securityClassification()
        .map(classification -> SecurityClassification.valueOf(classification.name()))
        .ifPresent(event.getCaseDetails()::setSecurityClassification);
    handlerResult.eventMetadata().ifPresent(metadata -> applyEventMetadata(event, metadata));
  }

  private void applyEventMetadata(DecentralisedCaseEvent event, EventMetadata eventMetadata) {
    var eventDetails = event.getEventDetails();
    eventDetails.setSummary(Optional.ofNullable(eventMetadata.getSummary()).orElse(eventDetails.getSummary()));
    eventDetails.setDescription(
        Optional.ofNullable(eventMetadata.getDescription()).orElse(eventDetails.getDescription())
    );
  }

  private uk.gov.hmcts.ccd.sdk.api.Event<?, ?, ?> getEventConfig(DecentralisedCaseEvent event) {
    try {
      return resolvedConfigRegistry.getRequiredEvent(
          event.getEventDetails().getCaseType(), event.getEventDetails().getEventId());
    } catch (IllegalArgumentException ex) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
    }
  }

  private record SubmissionOutcome(
      DecentralisedCaseDetails savedCaseDetails,
      Supplier<SubmitResponse<?>> responseSupplier
  ) {}

}
