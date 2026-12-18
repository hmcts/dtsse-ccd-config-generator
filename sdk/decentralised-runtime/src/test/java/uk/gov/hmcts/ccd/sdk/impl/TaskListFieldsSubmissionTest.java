package uk.gov.hmcts.ccd.sdk.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.node.TextNode;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import uk.gov.hmcts.ccd.data.casedetails.SecurityClassification;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedCaseDetails;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedCaseEvent;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedEventDetails;
import uk.gov.hmcts.ccd.domain.model.definition.CaseDetails;
import uk.gov.hmcts.ccd.sdk.ConfigBuilderImpl;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.api.CCD;
import uk.gov.hmcts.ccd.sdk.api.HasRole;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;
import uk.gov.hmcts.reform.idam.client.models.UserInfo;

class TaskListFieldsSubmissionTest {

  enum Phase {
    Open
  }

  enum Role implements HasRole {
    CASEWORKER;

    @Override
    public String getRole() {
      return "caseworker";
    }

    @Override
    public String getCaseTypePermissions() {
      return "CRU";
    }
  }

  static class Claim {
    @CCD(label = "Country")
    private String country;

    public String getCountry() {
      return country;
    }

    public void setCountry(String country) {
      this.country = country;
    }
  }

  @Test
  void theFieldsATaskListGeneratesNeverReachTheHandlerOrTheStore() {
    var config = new ResolvedCCDConfig<>(Claim.class, Phase.class, Role.class, Map.of(), com.google.common.collect.ImmutableSet.of(Phase.Open));
    var builder = new ConfigBuilderImpl<>(config);
    builder.caseType("TL", "Task list", "Task list");
    builder.jurisdiction("TLJ", "Task list", "Jurisdiction");
    builder.decentralisedEvent("makeClaim", event -> SubmitResponse.<Phase>defaultResponse())
        .forStates(Phase.Open).name("Make a claim")
        .taskList(list -> list.tab("nextSteps")).fields()
        .section("about-you", "About you", section -> { })
        .page("aboutPage").mandatory(Claim::getCountry);
    var registry = new ResolvedConfigRegistry(List.of(builder.build()));

    var submitHandler = mock(DecentralisedSubmissionHandler.class);
    var idam = mock(IdamService.class);
    var user = new IdamService.User("Bearer t", new UserInfo("sub", "uid", "name", "g", "f", List.of()));
    when(idam.retrieveUser("t")).thenReturn(user);
    Set<String> seen = new HashSet<>();
    when(submitHandler.apply(any(), eq(user))).thenAnswer(invocation -> {
      DecentralisedCaseEvent submitted = invocation.getArgument(0);
      seen.addAll(submitted.getCaseDetails().getData().keySet());
      seen.addAll(submitted.getCaseDetailsBefore().getData().keySet());
      return new CaseSubmissionHandler.CaseSubmissionHandlerResult(java.util.Optional.empty(),
          java.util.Optional.empty(), java.util.Optional.empty(), java.util.Optional.empty(),
          java.util.Optional.empty(), () -> SubmitResponse.builder().build());
    });
    var transactions = mock(CaseEventTransactionCoordinator.class);
    when(transactions.execute(eq(1L), any(), any(), any())).thenAnswer(invocation -> {
      var work = invocation
          .<Supplier<CaseEventTransactionCoordinator.CaseEventWrite<Supplier<SubmitResponse<?>>>>>getArgument(3);
      var saved = new DecentralisedCaseDetails();
      saved.setCaseDetails(new CaseDetails());
      return CaseEventTransactionCoordinator.TransactionResult.created(2L, saved, work.get().result());
    });
    var service = new CaseSubmissionService(registry, submitHandler, mock(LegacyCallbackSubmissionHandler.class),
        idam, transactions, mock(CaseDataRepository.class));

    service.submit(event(), "t", UUID.randomUUID());

    assertThat(seen).containsExactly("country");
  }

  private static DecentralisedCaseEvent event() {
    return DecentralisedCaseEvent.builder()
        .caseDetails(caseWith("Open"))
        .caseDetailsBefore(caseWith("Open"))
        .eventDetails(DecentralisedEventDetails.builder().caseType("TL").eventId("makeClaim").build())
        .build();
  }

  private static CaseDetails caseWith(String state) {
    var details = new CaseDetails();
    details.setReference(1L);
    details.setJurisdiction("TLJ");
    details.setCaseTypeId("TL");
    details.setState(state);
    details.setSecurityClassification(SecurityClassification.PUBLIC);
    var data = new HashMap<String, com.fasterxml.jackson.databind.JsonNode>();
    data.put("country", TextNode.valueOf("England"));
    data.put("aboutYouStatus", TextNode.valueOf("AVAILABLE"));
    data.put("aboutYouEntryPage", TextNode.valueOf("aboutPage"));
    data.put("makeClaimTaskListShown", TextNode.valueOf("Yes"));
    details.setData(data);
    return details;
  }
}
