package uk.gov.hmcts.ccd.sdk.taskmanagement.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SearchRequestCustomDeserializerTest {

  private ObjectMapper mapper;

  @BeforeEach
  void setUp() {
    mapper = new ObjectMapper();
    mapper.addMixIn(TaskSearchParameterBoolean.class, BooleanCreatorMixIn.class);
    mapper.addMixIn(TaskSearchParameterList.class, ListCreatorMixIn.class);
    SimpleModule module = new SimpleModule();
    module.addDeserializer(TaskSearchParameter.class, new SearchRequestCustomDeserializer());
    mapper.registerModule(module);
  }

  @Test
  void deserializesBooleanOperator() throws Exception {
    TaskSearchParameter<?> parameter = mapper.readValue("""
        {
          "key": "location",
          "operator": "BOOLEAN",
          "values": true
        }
        """, TaskSearchParameter.class);

    assertThat(parameter).isInstanceOf(TaskSearchParameterBoolean.class);
    assertThat(parameter.getKey()).isEqualTo(TaskSearchKey.LOCATION);
    assertThat(parameter.getOperator()).isEqualTo(TaskSearchOperator.BOOLEAN);
    assertThat(parameter.getValues()).isEqualTo(true);
  }

  @Test
  void deserializesInOperator() throws Exception {
    TaskSearchParameter<?> parameter = mapper.readValue("""
        {
          "key": "case_id",
          "operator": "IN",
          "values": ["111", "222"]
        }
        """, TaskSearchParameter.class);

    assertThat(parameter).isInstanceOf(TaskSearchParameterList.class);
    assertThat(parameter.getKey()).isEqualTo(TaskSearchKey.CASE_ID);
    assertThat(parameter.getOperator()).isEqualTo(TaskSearchOperator.IN);
    assertThat(parameter.getValues()).isEqualTo(List.of("111", "222"));
  }

  @Test
  void rejectsMissingOperator() {
    assertThatThrownBy(() -> mapper.readValue("""
        {
          "key": "location",
          "values": ["x"]
        }
        """, TaskSearchParameter.class))
        .isInstanceOf(RuntimeException.class)
        .hasMessage(
            "Each search_parameter element must have 'key', 'values' and 'operator' fields present and populated.");
  }

  @Test
  void rejectsUnsupportedOperator() {
    assertThatThrownBy(() -> mapper.readValue("""
        {
          "key": "location",
          "operator": "BETWEEN",
          "values": ["a", "b"]
        }
        """, TaskSearchParameter.class))
        .isInstanceOf(RuntimeException.class)
        .hasMessage(
            "Each search_parameter element must have 'key', 'values' and 'operator' fields present and populated.");
  }

  abstract static class BooleanCreatorMixIn {
    @JsonCreator
    BooleanCreatorMixIn(
        @JsonProperty("key") TaskSearchKey key,
        @JsonProperty("operator") TaskSearchOperator operator,
        @JsonProperty("values") boolean values) {
    }
  }

  abstract static class ListCreatorMixIn {
    @JsonCreator
    ListCreatorMixIn(
        @JsonProperty("key") TaskSearchKey key,
        @JsonProperty("operator") TaskSearchOperator operator,
        @JsonProperty("values") List<String> values) {
    }
  }
}
