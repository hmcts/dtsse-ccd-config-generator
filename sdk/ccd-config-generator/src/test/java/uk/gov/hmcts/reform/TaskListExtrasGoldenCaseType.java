package uk.gov.hmcts.reform;

import static uk.gov.hmcts.ccd.sdk.api.Permission.CRU;
import static uk.gov.hmcts.reform.fpl.enums.UserRole.CAFCASS;
import static uk.gov.hmcts.reform.fpl.enums.UserRole.HMCTS_ADMIN;

import org.springframework.stereotype.Component;
import uk.gov.hmcts.ccd.sdk.api.CCDConfig;
import uk.gov.hmcts.ccd.sdk.api.DecentralisedConfigBuilder;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;
import uk.gov.hmcts.reform.fpl.enums.State;
import uk.gov.hmcts.reform.fpl.enums.UserRole;

/**
 * A task list event that opts into the summary page of every answer, start again, the intro wording and a cancel
 * link, with a history-only role the generated event must not grant.
 */
@Component
public class TaskListExtrasGoldenCaseType implements CCDConfig<TaskListExtrasGoldenCaseData, State, UserRole> {

  @Override
  public void configureDecentralised(DecentralisedConfigBuilder<TaskListExtrasGoldenCaseData, State, UserRole> builder) {
    builder.caseType("TaskListExtrasGolden", "Task list extras golden", "Task list extras golden case type");
    builder.jurisdiction("TLE", "Task list extras golden", "Task list extras golden jurisdiction");

    builder.decentralisedEvent("makeClaim", event -> SubmitResponse.<State>defaultResponse())
        .forStates(State.Open)
        .name("Make a claim")
        .grant(CRU, HMCTS_ADMIN)
        .grantHistoryOnly(CAFCASS)
        .taskList(list -> list.tab("nextSteps", "Next steps").submitSection("checkAndSubmit")
            .summaryPage("checkAnswers", "Check your answers", "Check your answers before you continue.")
            .startAgain("Start again", "Start your claim again",
                "If you start again, all the answers you have given so far will be deleted.",
                "Do you want to delete your answers and start again?", "Delete my answers")
            .intro("Provide more details", "Your answers will be saved.", "Resume claim",
                "You have already answered some questions.")
            .cancelLink("Cancel", "/cases"))
        .fields()
        .section("about-you", "About you", section -> { })
        .page("aboutPage")
        .mandatory(TaskListExtrasGoldenCaseData::getCountry)
        .section("checkAndSubmit", "Check your answers and submit", section -> { })
        .page("sotPage")
        .mandatory(TaskListExtrasGoldenCaseData::getStatementOfTruth);
  }
}
