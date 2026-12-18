package uk.gov.hmcts.reform;

import static uk.gov.hmcts.ccd.sdk.api.Permission.CRU;
import static uk.gov.hmcts.reform.fpl.enums.UserRole.HMCTS_ADMIN;

import org.springframework.stereotype.Component;
import uk.gov.hmcts.ccd.sdk.api.CCDConfig;
import uk.gov.hmcts.ccd.sdk.api.DecentralisedConfigBuilder;
import uk.gov.hmcts.ccd.sdk.api.callback.AboutToStartOrSubmitResponse;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;
import uk.gov.hmcts.reform.fpl.enums.State;
import uk.gov.hmcts.reform.fpl.enums.UserRole;

/**
 * A task list event with no tab of its own declared, so the task list tab is created for it: two sections, one that
 * applies only when rent is claimed, one page with a mid-event handler and the others without.
 */
@Component
public class TaskListGoldenCaseType implements CCDConfig<TaskListGoldenCaseData, State, UserRole> {

  @Override
  public void configureDecentralised(DecentralisedConfigBuilder<TaskListGoldenCaseData, State, UserRole> builder) {
    builder.caseType("TaskListGolden", "Task list golden", "Task list golden case type");
    builder.jurisdiction("TLG", "Task list golden", "Task list golden jurisdiction");

    builder.decentralisedEvent("makeClaim", event -> SubmitResponse.<State>defaultResponse())
        .forStates(State.Open)
        .name("Make a claim")
        .grant(CRU, HMCTS_ADMIN)
        .taskList(list -> list.tab("nextSteps", "Next steps").submitSection("checkAndSubmit"))
        .fields()
        .section("about-you", "About you", section -> section.group("1. Your claim").completedBy("contactPage"))
        .page("aboutPage", (details, before) ->
            AboutToStartOrSubmitResponse.<TaskListGoldenCaseData, State>builder().data(details.getData()).build())
        .mandatory(TaskListGoldenCaseData::getCountry)
        .optional(TaskListGoldenCaseData::getClaimsRent)
        .page("contactPage")
        .mandatory(TaskListGoldenCaseData::getYourName)
        .section("rent", "Proof of rent", section -> section
            .appliesWhen(data -> "Yes".equals(data.getClaimsRent())).requires("about-you"))
        .page("rentPage")
        .mandatory(TaskListGoldenCaseData::getRentDue)
        .section("checkAndSubmit", "Check your answers", section -> section.group("2. Submit"))
        .page("sotPage")
        .showCondition("[STATE]=\"Open\"")
        .mandatory(TaskListGoldenCaseData::getStatementOfTruth);
  }
}
