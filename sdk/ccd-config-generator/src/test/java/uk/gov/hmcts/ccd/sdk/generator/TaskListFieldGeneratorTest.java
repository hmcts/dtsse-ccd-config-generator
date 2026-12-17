package uk.gov.hmcts.ccd.sdk.generator;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.util.List;
import java.util.Map;
import lombok.SneakyThrows;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListCase;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListFixtures;
import uk.gov.hmcts.reform.fpl.enums.State;
import uk.gov.hmcts.reform.fpl.enums.UserRole;

public class TaskListFieldGeneratorTest {

  @Rule
  public TemporaryFolder tmp = new TemporaryFolder();

  @Test
  @SneakyThrows
  public void declaresTheCaseFieldsTheTaskListTabReads() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.threeSections(builder);
    var config = builder.build();

    new TaskListFieldGenerator<TaskListCase, State, UserRole>().write(tmp.getRoot(), config);
    new CaseTypeTabGenerator<TaskListCase, State, UserRole>().write(tmp.getRoot(), config);

    List<Map<String, Object>> fields = new ObjectMapper().readValue(new File(tmp.getRoot(), "CaseField.json"),
        new TypeReference<>() { });
    assertThat(fields).anySatisfy(field -> {
      assertThat(field.get("ID")).isEqualTo("aboutYouStatus");
      assertThat(field.get("FieldType")).isEqualTo("Text");
    });
    assertThat(fields).anySatisfy(field -> {
      assertThat(field.get("ID")).isEqualTo("makeClaimTaskListShown");
      assertThat(field.get("FieldType")).isEqualTo("YesOrNo");
    });
    assertThat(fields).anySatisfy(field -> {
      assertThat(field.get("ID")).isEqualTo("taskList_aboutYou_inProgress");
      assertThat(field.get("FieldType")).isEqualTo("Label");
    });
    assertThat(fields).extracting(field -> field.get("ID")).doesNotHaveDuplicates();
  }

  @Test
  @SneakyThrows
  public void onlyTheRolesOfTheEventReadTheGeneratedFields() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.threeSections(builder);
    builder.event("other").forState(State.Open).name("Other")
        .grant(uk.gov.hmcts.ccd.sdk.api.Permission.CRU, UserRole.HMCTS_ADMIN)
        .fields().page("p").optional(TaskListCase::getNotes);
    var config = builder.build();

    new AuthorisationCaseFieldGenerator<TaskListCase, State, UserRole>().write(tmp.getRoot(), config);

    var folder = new File(tmp.getRoot(), "AuthorisationCaseField");
    var mapper = new ObjectMapper();
    List<Map<String, Object>> eventRole = mapper.readValue(
        new File(folder, UserRole.LOCAL_AUTHORITY.getRole() + ".json"), new TypeReference<>() { });
    List<Map<String, Object>> otherRole = mapper.readValue(
        new File(folder, UserRole.HMCTS_ADMIN.getRole() + ".json"), new TypeReference<>() { });
    assertThat(eventRole).extracting(row -> row.get("CaseFieldID")).contains("aboutYouStatus",
        "makeClaimTaskListShown", "taskList_aboutYou_done");
    assertThat(otherRole).extracting(row -> row.get("CaseFieldID")).doesNotContain("aboutYouStatus",
        "makeClaimTaskListShown", "taskList_aboutYou_done");
  }

  @Test
  @SneakyThrows
  public void theSummaryFieldIsReadableByTheRolesOfTheEventWhateverTheGrants() {
    for (boolean explicit : new boolean[] {false, true}) {
      var builder = TaskListFixtures.newBuilder();
      var event = TaskListFixtures.event(builder).grantHistoryOnly(UserRole.HMCTS_ADMIN);
      if (explicit) {
        event.explicitGrants();
      }
      event.taskList(t -> t.tab("nextSteps").submitSection("s").summaryPage("check", "Check", "Check.")).fields()
          .section("a", "A", s -> { }).page("p").mandatory(TaskListCase::getCountry)
          .section("s", "S", s -> { }).page("q").mandatory(TaskListCase::getYourName);
      var out = tmp.newFolder();

      new AuthorisationCaseFieldGenerator<TaskListCase, State, UserRole>().write(out, builder.build());

      var folder = new File(out, "AuthorisationCaseField");
      var mapper = new ObjectMapper();
      List<Map<String, Object>> reader = mapper.readValue(
          new File(folder, UserRole.LOCAL_AUTHORITY.getRole() + ".json"), new TypeReference<>() { });
      assertThat(reader).as("explicit " + explicit).anySatisfy(row -> {
        assertThat(row.get("CaseFieldID")).isEqualTo("makeClaimSummary");
        assertThat((String) row.get("CRUD")).contains("R");
      });
      File historyOnly = new File(folder, UserRole.HMCTS_ADMIN.getRole() + ".json");
      if (historyOnly.exists()) {
        List<Map<String, Object>> rows = mapper.readValue(historyOnly, new TypeReference<>() { });
        assertThat(rows).extracting(row -> row.get("CaseFieldID")).as("explicit " + explicit)
            .doesNotContain("makeClaimSummary");
      }
    }
  }
}
