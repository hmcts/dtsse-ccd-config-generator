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
      assertThat(field.get("ID")).isEqualTo("taskList_makeClaim_aboutYou_inProgress");
      assertThat(field.get("FieldType")).isEqualTo("Label");
    });
    assertThat(fields).extracting(field -> field.get("ID")).doesNotHaveDuplicates();
  }
}
