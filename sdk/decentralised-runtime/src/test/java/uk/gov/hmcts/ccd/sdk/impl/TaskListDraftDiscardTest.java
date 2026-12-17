package uk.gov.hmcts.ccd.sdk.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import uk.gov.hmcts.ccd.data.casedetails.SecurityClassification;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedCaseEvent;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedEventDetails;
import uk.gov.hmcts.ccd.domain.model.definition.CaseDetails;
import uk.gov.hmcts.ccd.sdk.ConfigBuilderImpl;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;
import uk.gov.hmcts.ccd.sdk.runtime.TaskListRuntime;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListDraftChanges;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListDraftStore;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListHooks;
import uk.gov.hmcts.reform.idam.client.models.UserInfo;

class TaskListDraftDiscardTest {

  private static final ObjectMapper MAPPER = new ObjectMapper();

  private static final class Store implements TaskListDraftStore {
    private Optional<String> draft = Optional.of("{\"country\":\"England\",\"savedPageIds\":[\"aboutPage\"]}");
    int resets;
    boolean failing;

    @Override
    public Optional<String> load(long caseReference, String eventId) {
      return draft;
    }

    @Override
    public void patch(long caseReference, String eventId, TaskListDraftChanges changes) {
    }

    @Override
    public void reset(long caseReference, String eventId) {
      resets++;
      if (failing) {
        throw new IllegalStateException("the store is down");
      }
      draft = Optional.of("{}");
    }
  }

  private DecentralisedSubmissionHandler handler(Store store) {
    var config = new ResolvedCCDConfig<>(TaskListFieldsSubmissionTest.Claim.class,
        TaskListFieldsSubmissionTest.Phase.class, TaskListFieldsSubmissionTest.Role.class, Map.of(),
        com.google.common.collect.ImmutableSet.of(TaskListFieldsSubmissionTest.Phase.Open));
    var builder = new ConfigBuilderImpl<>(config);
    builder.caseType("TL", "Task list", "Task list");
    builder.jurisdiction("TLJ", "Task list", "Jurisdiction");
    builder.decentralisedEvent("makeClaim", event -> SubmitResponse.<TaskListFieldsSubmissionTest.Phase>defaultResponse())
        .forStates(TaskListFieldsSubmissionTest.Phase.Open).name("Make a claim")
        .taskList(list -> list.tab("nextSteps")).fields()
        .section("about-you", "About you", section -> { })
        .page("aboutPage").mandatory(TaskListFieldsSubmissionTest.Claim::getCountry);
    var registry = new ResolvedConfigRegistry(List.of(builder.build()));
    var beans = new DefaultListableBeanFactory();
    beans.registerSingleton("store", store);
    var runtime = new TaskListRuntime(registry, MAPPER,
        (ObjectProvider) beans.getBeanProvider(TaskListDraftStore.class),
        (ObjectProvider) beans.getBeanProvider(TaskListHooks.class));
    var runtimes = new DefaultListableBeanFactory();
    runtimes.registerSingleton("runtime", runtime);
    var repository = mock(CaseDataRepository.class);
    when(repository.findState(1L)).thenReturn(Optional.of("Open"));
    return new DecentralisedSubmissionHandler(registry, MAPPER, repository,
        (ObjectProvider) runtimes.getBeanProvider(TaskListRuntime.class));
  }

  private static DecentralisedCaseEvent event() {
    var details = new CaseDetails();
    details.setReference(1L);
    details.setJurisdiction("TLJ");
    details.setCaseTypeId("TL");
    details.setState("Open");
    details.setSecurityClassification(SecurityClassification.PUBLIC);
    var data = new HashMap<String, JsonNode>();
    data.put("country", TextNode.valueOf("England"));
    details.setData(data);
    return DecentralisedCaseEvent.builder()
        .caseDetails(details)
        .caseDetailsBefore(details)
        .eventDetails(DecentralisedEventDetails.builder().caseType("TL").eventId("makeClaim").build())
        .build();
  }

  @Test
  void theDraftIsDiscardedOnlyOnceTheEventHasCommitted() throws Exception {
    var store = new Store();
    var user = new IdamService.User("Bearer t", new UserInfo("sub", "uid", "name", "g", "f", List.of()));

    var result = handler(store).apply(event(), user);

    assertThat(store.resets).as("a rollback never runs the response supplier, so the draft stays").isZero();
    result.responseSupplier().get();
    assertThat(store.resets).isEqualTo(1);
  }

  @Test
  void aDraftStoreFailingAfterTheCommitDoesNotFailTheRequest() throws Exception {
    var store = new Store();
    store.failing = true;
    var user = new IdamService.User("Bearer t", new UserInfo("sub", "uid", "name", "g", "f", List.of()));

    var result = handler(store).apply(event(), user);

    assertThat(result.responseSupplier().get()).isNotNull();
    assertThat(store.resets).isEqualTo(1);
  }
}
