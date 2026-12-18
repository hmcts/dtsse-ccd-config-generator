package uk.gov.hmcts.ccd.sdk.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.api.callback.AboutToStartOrSubmitResponse;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;
import uk.gov.hmcts.ccd.sdk.tasklist.InMemoryDraftStore;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListCase;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListDraftStore;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListFixtures;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListHooks;
import uk.gov.hmcts.reform.ccd.client.model.CallbackRequest;
import uk.gov.hmcts.reform.ccd.client.model.CaseDetails;
import uk.gov.hmcts.reform.fpl.enums.State;

@SuppressWarnings({"unchecked", "rawtypes"})
public class TaskListStartTest {

  private static final long CASE = 77L;
  private static final ObjectMapper MAPPER = new ObjectMapper().registerModule(new JavaTimeModule());

  private final InMemoryDraftStore store = new InMemoryDraftStore();
  private final AtomicReference<TaskListCase> seenByCallback = new AtomicReference<>();

  private CcdCallbackExecutor executor(boolean typedCallback) {
    var builder = TaskListFixtures.newBuilder();
    var event = builder.decentralisedEvent(TaskListFixtures.EVENT, e -> SubmitResponse.<State>defaultResponse())
        .forStates(State.Open).name("Make a claim");
    if (typedCallback) {
      event.aboutToStartCallback(details -> {
        seenByCallback.set(details.getData());
        return AboutToStartOrSubmitResponse.<TaskListCase, State>builder().data(details.getData()).build();
      });
    }
    event.taskList(t -> t.tab("nextSteps")).fields()
        .section("a", "A", s -> { }).page("p1").mandatory(TaskListCase::getCountry)
        .optional(TaskListCase::getYourName);
    var registry = new ResolvedConfigRegistry(List.of(builder.build()));
    var beans = new DefaultListableBeanFactory();
    beans.registerSingleton("store", store);
    var runtime = new TaskListRuntime(registry, MAPPER,
        (ObjectProvider) beans.getBeanProvider(TaskListDraftStore.class),
        (ObjectProvider) beans.getBeanProvider(TaskListHooks.class));
    return new CcdCallbackExecutor(registry, MAPPER, (ObjectProvider) beans.getBeanProvider(Object.class),
        (ObjectProvider) new DefaultListableBeanFactory() {{ registerSingleton("runtime", runtime); }}
            .getBeanProvider(TaskListRuntime.class));
  }

  private static CallbackRequest request() {
    Map<String, Object> data = new HashMap<>();
    data.put("country", "England");
    data.put("yourName", "A");
    var details = CaseDetails.builder().id(CASE).caseTypeId("TL_CASE").state("Open").data(data).build();
    return CallbackRequest.builder().eventId(TaskListFixtures.EVENT).caseDetails(details).build();
  }

  @Test
  public void aTypedAboutToStartCallbackIsRunAndGivenTheSavedAnswers() {
    store.put(CASE, TaskListFixtures.EVENT, """
        {"yourName":"B","savedPageIds":[]}""");

    executor(true).aboutToStart(request(), "token", null);

    assertThat(seenByCallback.get().getYourName()).isEqualTo("B");
  }

  @Test
  public void theDefaultStartBringsBackTheSavedAnswers() {
    store.put(CASE, TaskListFixtures.EVENT, """
        {"yourName":"B","savedPageIds":[]}""");

    var response = executor(false).aboutToStart(request(), "token", null);

    assertThat(((TaskListCase) response.getData()).getYourName()).isEqualTo("B");
  }
}
