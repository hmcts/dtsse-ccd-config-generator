package uk.gov.hmcts.ccd.sdk.taskmanagement.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.gov.hmcts.ccd.sdk.taskmanagement.model.TaskPayload;

class TaskSearchModelTest {

  private final ObjectMapper mapper = new ObjectMapper();

  @Test
  void searchKeyExposesSnakeCaseValues() {
    assertThat(TaskSearchKey.CASE_ID.value()).isEqualTo("case_id");
    assertThat(TaskSearchKey.CASE_ID.toString()).isEqualTo("case_id");
    assertThat(TaskSearchKey.CASE_ID_CAMEL_CASE.value()).isEqualTo("caseId");
    assertThat(TaskSearchKey.values()).hasSizeGreaterThan(5);
  }

  @Test
  void searchOperatorParsesKnownValuesAndRejectsUnknown() {
    assertThat(TaskSearchOperator.from("IN")).isEqualTo(TaskSearchOperator.IN);
    assertThat(TaskSearchOperator.BOOLEAN.getValue()).isEqualTo("BOOLEAN");
    assertThat(TaskSearchOperator.BETWEEN.toString()).isEqualTo("BETWEEN");
    assertThatThrownBy(() -> TaskSearchOperator.from("NOPE"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("unsupported operator");
  }

  @Test
  void sortFieldExposesIdAndMappedNames() {
    assertThat(TaskSortField.DUE_DATE_SNAKE_CASE.toString()).isEqualTo("due_date");
    assertThat(TaskSortField.DUE_DATE_SNAKE_CASE.getId()).isEqualTo("due_date");
    assertThat(TaskSortField.DUE_DATE_SNAKE_CASE.getDbColumnName()).isEqualTo("due_date_time");
    assertThat(TaskSortField.DUE_DATE_SNAKE_CASE.getCftVariableName()).isEqualTo("dueDateTime");
    assertThat(TaskSortField.TASK_ID.getId()).isEqualTo("taskId");
  }

  @Test
  void sortOrderAndRequestContextUseJsonValues() {
    assertThat(TaskSortOrder.ASCENDANT.toString()).isEqualTo("asc");
    assertThat(TaskSortOrder.DESCENDANT.toString()).isEqualTo("desc");
    assertThat(TaskRequestContext.ALL_WORK.toString()).isEqualTo("ALL_WORK");
    assertThat(TaskRequestContext.AVAILABLE_TASKS.toString()).isEqualTo("AVAILABLE_TASKS");
  }

  @Test
  void parameterTypesExposeKeyOperatorAndValues() {
    TaskSearchParameterBoolean booleanParameter =
        new TaskSearchParameterBoolean(TaskSearchKey.LOCATION, TaskSearchOperator.BOOLEAN, true);
    assertThat(booleanParameter.getKey()).isEqualTo(TaskSearchKey.LOCATION);
    assertThat(booleanParameter.getOperator()).isEqualTo(TaskSearchOperator.BOOLEAN);
    assertThat(booleanParameter.getValues()).isTrue();
    assertThat(booleanParameter.equals(
        new TaskSearchParameterBoolean(TaskSearchKey.LOCATION, TaskSearchOperator.BOOLEAN, true))).isTrue();
    assertThat(booleanParameter.toString()).isNotBlank();

    TaskSearchParameterList listParameter = TaskSearchParameterList.builder()
        .key(TaskSearchKey.STATE)
        .operator(TaskSearchOperator.IN)
        .values(List.of("assigned"))
        .build();
    assertThat(listParameter.getValues()).containsExactly("assigned");
    assertThat(new TaskSearchParameterList(
        TaskSearchKey.STATE, TaskSearchOperator.IN, List.of("x")).getKey())
        .isEqualTo(TaskSearchKey.STATE);
  }

  @Test
  void sortingParameterAndGetTasksResponseRoundTrip() throws Exception {
    TaskSortingParameter sorting =
        new TaskSortingParameter(TaskSortField.CASE_NAME_SNAKE_CASE, TaskSortOrder.DESCENDANT);
    assertThat(sorting.getSortBy()).isEqualTo(TaskSortField.CASE_NAME_SNAKE_CASE);
    assertThat(sorting.getSortOrder()).isEqualTo(TaskSortOrder.DESCENDANT);
    assertThat(sorting).isEqualTo(
        new TaskSortingParameter(TaskSortField.CASE_NAME_SNAKE_CASE, TaskSortOrder.DESCENDANT));

    ObjectMapper snake = mapper.copy()
        .setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE);
    GetTasksResponse response = GetTasksResponse.builder()
        .tasks(List.of(TaskPayload.builder().build()))
        .totalRecords(1)
        .build();
    String json = snake.writeValueAsString(response);
    assertThat(json).contains("total_records");
    GetTasksResponse parsed = snake.readValue(json, GetTasksResponse.class);
    assertThat(parsed.getTotalRecords()).isEqualTo(1);
    assertThat(parsed.getTasks()).hasSize(1);
  }
}
