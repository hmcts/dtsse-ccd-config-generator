package uk.gov.hmcts.ccd.sdk.tasklist;

import com.google.common.collect.ImmutableSet;
import java.util.Map;
import uk.gov.hmcts.ccd.sdk.ConfigBuilderImpl;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.api.Event.EventBuilder;
import uk.gov.hmcts.ccd.sdk.api.Permission;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;
import uk.gov.hmcts.reform.fpl.enums.State;
import uk.gov.hmcts.reform.fpl.enums.UserRole;

/** Builds the task list events the tests declare. */
public final class TaskListFixtures {

  public static final String EVENT = "makeClaim";

  private TaskListFixtures() {
  }

  public static ConfigBuilderImpl<TaskListCase, State, UserRole> newBuilder() {
    var config = new ResolvedCCDConfig<>(TaskListCase.class, State.class, UserRole.class, Map.of(),
        ImmutableSet.copyOf(State.values()));
    var builder = new ConfigBuilderImpl<>(config);
    builder.caseType("TL_CASE", "Task list", "Task list case type");
    builder.jurisdiction("TLJ", "Task list jurisdiction", "Jurisdiction");
    return builder;
  }

  public static EventBuilder<TaskListCase, UserRole, State> event(ConfigBuilderImpl<TaskListCase, State, UserRole> builder) {
    return builder.decentralisedEvent(EVENT, event -> SubmitResponse.<State>defaultResponse(), event ->
            event.caseData())
        .forStates(State.Open)
        .name("Make a claim")
        .grant(Permission.CRU, UserRole.LOCAL_AUTHORITY);
  }

  /** Three sections: about, rent (only when rent is claimed, after about) and submit. */
  public static EventBuilder<TaskListCase, UserRole, State> threeSections(
      ConfigBuilderImpl<TaskListCase, State, UserRole> builder) {
    var event = event(builder).taskList(t -> t.tab("nextSteps").submitSection("checkAndSubmit"));
    event.fields()
        .section("aboutYou", "About you", s -> s.group("1. Your claim").completedBy("contactDetails"))
        .page("aboutPage")
        .mandatory(TaskListCase::getCountry)
        .optional(TaskListCase::getClaimsRent)
        .optional(TaskListCase::getTags)
        .page("defendantPage")
        .complex(TaskListCase::getDefendant)
          .mandatory(TaskListCase.Person::getFirstName)
          .readonly(TaskListCase.Person::getDerivedName)
          .complex(TaskListCase.Person::getContact)
            .mandatory(TaskListCase.Contact::getPhone)
            .readonly(TaskListCase.Contact::getDerivedPhone)
            .done()
          .done()
        .page("contactDetails")
        .mandatory(TaskListCase::getYourName)
        .optional(TaskListCase::getYourEmail)
        .section("rent", "Proof of rent", s -> s
            .appliesWhen(data -> "Yes".equals(data.getClaimsRent())).requires("aboutYou"))
        .page("rentPage")
        .mandatory(TaskListCase::getRentDue)
        .page("notesPage")
        .showCondition("country!=\"Wales\"")
        .optional(TaskListCase::getNotes)
        .section("checkAndSubmit", "Check your answers", s -> s.group("2. Submit"))
        .page("sotPage")
        .mandatory(TaskListCase::getStatementOfTruth);
    return event;
  }
}
