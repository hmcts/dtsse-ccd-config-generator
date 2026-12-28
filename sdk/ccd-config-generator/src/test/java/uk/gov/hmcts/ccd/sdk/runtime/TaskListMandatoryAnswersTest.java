package uk.gov.hmcts.ccd.sdk.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Before;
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
import uk.gov.hmcts.reform.fpl.enums.State;

/**
 * Manage Case leaves out of its own check a mandatory question whose show condition reads another page, as it reads
 * the condition against the page's own fields only, so a page entered from the task list is checked on the server.
 */
@SuppressWarnings({"unchecked", "rawtypes"})
public class TaskListMandatoryAnswersTest {

  private static final long CASE = 5151L;
  private static final ObjectMapper MAPPER = new ObjectMapper().registerModule(new JavaTimeModule());

  private final InMemoryDraftStore store = new InMemoryDraftStore();
  private final AtomicInteger rentPageHandled = new AtomicInteger();
  private CcdCallbackExecutor executor;

  @Before
  public void setUp() {
    var builder = TaskListFixtures.newBuilder();
    builder.decentralisedEvent(TaskListFixtures.EVENT, e -> SubmitResponse.<State>defaultResponse())
        .forStates(State.Open).name("Make a claim")
        .taskList(t -> t.tab("nextSteps").submitSection("checkAndSubmit")).fields()
        .section("aboutYou", "About you", s -> { })
        .page("aboutPage").mandatory(TaskListCase::getCountry).optional(TaskListCase::getClaimsRent)
        .page("defendantPage")
        .complex(TaskListCase::getDefendant).mandatory(TaskListCase.Person::getFirstName).done()
        .page("phonePage").pageLabel("Defendant's phone")
        .complex(TaskListCase::getDefendant)
          .complex(TaskListCase.Person::getContact).mandatory(TaskListCase.Contact::getPhone).done()
        .done()
        .section("rent", "Rent", s -> s.requires("aboutYou"))
        .page("rentPage", (details, before) -> {
          rentPageHandled.incrementAndGet();
          return AboutToStartOrSubmitResponse.<TaskListCase, State>builder().data(details.getData()).build();
        })
        .mandatory(TaskListCase::getRentDue, "claimsRent=\"Yes\"")
        .mandatory(TaskListCase::getRentPaid, "claimsRent=\"Yes\"")
        .optional(TaskListCase::getNotes)
        .section("checkAndSubmit", "Check your answers", s -> { })
        .page("sotPage").mandatory(TaskListCase::getStatementOfTruth);
    var registry = new ResolvedConfigRegistry(List.of(builder.build()));
    var beans = new DefaultListableBeanFactory();
    beans.registerSingleton("store", store);
    var runtime = new TaskListRuntime(registry, MAPPER,
        (ObjectProvider) beans.getBeanProvider(TaskListDraftStore.class),
        (ObjectProvider) beans.getBeanProvider(TaskListHooks.class));
    var runtimes = new DefaultListableBeanFactory();
    runtimes.registerSingleton("runtime", runtime);
    executor = new CcdCallbackExecutor(registry, MAPPER, (ObjectProvider) beans.getBeanProvider(Object.class),
        (ObjectProvider) runtimes.getBeanProvider(TaskListRuntime.class));
  }

  /** Manage Case sends only the fields of the pages visited since the user entered the event. */
  private AboutToStartOrSubmitResponse midEvent(String page, Map<String, Object> pageData) throws Exception {
    Map<String, Object> data = new HashMap<>(pageData);
    data.put("tags", List.of());
    Map<String, Object> details = new HashMap<>();
    details.put("id", CASE);
    details.put("jurisdiction", "TLJ");
    details.put("case_type_id", "TL_CASE");
    details.put("state", "Open");
    details.put("case_data", data);
    ObjectNode body = MAPPER.createObjectNode();
    body.put("event_id", TaskListFixtures.EVENT);
    body.put("ignore_warning", false);
    body.set("case_details", MAPPER.valueToTree(details));
    body.set("case_details_before", MAPPER.valueToTree(details));
    return executor.midEvent(MAPPER.treeToValue(body, CallbackRequest.class), page);
  }

  @Test
  public void aShownMandatoryQuestionWhoseConditionReadsAnotherPageMustBeAnswered() throws Exception {
    midEvent("aboutPage", Map.of("country", "England", "claimsRent", "Yes"));

    AboutToStartOrSubmitResponse response = midEvent("rentPage", Map.of("notes", "Entered from the task list"));

    assertThat(response.getErrors()).containsExactly("Enter an answer for “Rent due”",
        "Select an answer for “Is the rent paid?”");
    assertThat(rentPageHandled).hasValue(0);
    assertThat(store.draft(CASE, TaskListFixtures.EVENT).path("savedPageIds").toString()).doesNotContain("rentPage");
  }

  @Test
  public void aPageIsAcceptedOnceItsShownMandatoryQuestionsAreAnswered() throws Exception {
    midEvent("aboutPage", Map.of("country", "England", "claimsRent", "Yes"));

    AboutToStartOrSubmitResponse response = midEvent("rentPage", Map.of("rentDue", "500", "rentPaid", "No"));

    assertThat(response.getErrors()).isNullOrEmpty();
    assertThat(rentPageHandled).hasValue(1);
    assertThat(store.draft(CASE, TaskListFixtures.EVENT).path("savedPageIds").toString()).contains("rentPage");
  }

  @Test
  public void aComplexAskedOnTwoPagesIsCheckedOnEachPageForTheMembersThatPageAsks() throws Exception {
    AboutToStartOrSubmitResponse named = midEvent("defendantPage", Map.of("defendant", Map.of("firstName", "Ada")));
    AboutToStartOrSubmitResponse noPhone = midEvent("phonePage", Map.of("defendant", Map.of("contact", Map.of())));

    assertThat(named.getErrors()).isNullOrEmpty();
    assertThat(noPhone.getErrors()).containsExactly("Enter an answer for “Defendant's phone”");
  }

  @Test
  public void aMandatoryQuestionHiddenByAnotherPagesAnswerNeedNotBeAnswered() throws Exception {
    midEvent("aboutPage", Map.of("country", "England", "claimsRent", "No"));

    AboutToStartOrSubmitResponse response = midEvent("rentPage", Map.of());

    assertThat(response.getErrors()).isNullOrEmpty();
    assertThat(rentPageHandled).hasValue(1);
  }
}
