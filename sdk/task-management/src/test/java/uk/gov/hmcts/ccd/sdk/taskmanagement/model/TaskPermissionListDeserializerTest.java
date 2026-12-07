package uk.gov.hmcts.ccd.sdk.taskmanagement.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class TaskPermissionListDeserializerTest {

  @Test
  void deserialisesArrayNullAndObjectShapes() throws Exception {
    TaskPermissionListDeserializer deserializer = new TaskPermissionListDeserializer();
    ObjectMapper codec = new ObjectMapper();

    assertThat(deserializer.deserialize(codec.createParser("null"), null)).isNull();
    assertThat(deserializer.deserialize(codec.createParser("[]"), null)).isEmpty();
    assertThat(deserializer.deserialize(codec.createParser("{\"Read\":true}"), null)).isEmpty();
    assertThat(deserializer.deserialize(codec.createParser("""
        [{"role_name":"judge","permissions":["READ"]}]
        """), null))
        .singleElement()
        .satisfies(permission -> {
          assertThat(permission.getRoleName()).isEqualTo("judge");
          assertThat(permission.getPermissions()).containsExactly("READ");
        });
  }
}
