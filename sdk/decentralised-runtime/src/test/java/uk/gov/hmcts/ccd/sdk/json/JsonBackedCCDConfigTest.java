package uk.gov.hmcts.ccd.sdk.json;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.Maps;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.DefaultResourceLoader;
import uk.gov.hmcts.ccd.sdk.ConfigBuilderImpl;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.api.HasRole;
import uk.gov.hmcts.ccd.sdk.impl.json.JsonCallbackBridge;

class JsonBackedCCDConfigTest {

  @TempDir
  Path definitions;

  private JsonCCDConfigSupport support;
  private String jsonRoot;

  @BeforeEach
  void setUp() {
    support = new JsonCCDConfigSupport(new DefaultResourceLoader(), new ObjectMapper(), mock(JsonCallbackBridge.class));
    jsonRoot = definitions.toUri().toString();
  }

  @Test
  void loadsCaseTypeFromSingleJsonFileAndOptionalStateFolder() throws IOException {
    writeCaseType("TEST", "JUR");
    Files.writeString(definitions.resolve("CaseEvent.json"), """
        [{"ID": "view", "CaseTypeID": "TEST", "Name": "View", "Description": "View case"}]
        """);
    Files.createDirectory(definitions.resolve("State"));
    Files.writeString(definitions.resolve("State/labels.json"), """
        [
          {"ID": "OPEN", "CaseTypeID": "TEST", "Name": "Open"},
          {"ID": "CLOSED", "CaseTypeID": "OTHER", "Name": "Ignored"}
        ]
        """);

    ConfigBuilderImpl<TestCase, TestState, TestRole> builder = builder();
    config("TEST").configure(builder);
    ResolvedCCDConfig<TestCase, TestState, TestRole> resolved = builder.build();

    assertThat(resolved.getJurId()).isEqualTo("JUR");
    assertThat(resolved.labelForState("OPEN")).contains("Open");
    assertThat(resolved.labelForState("CLOSED")).isEmpty();
    assertThat(resolved.getEvents()).containsKey("view");
  }

  @Test
  void readsCaseEventDefinitionsFromSortedDirectory() throws IOException {
    writeCaseType("TEST", "JUR");
    Path events = Files.createDirectory(definitions.resolve("CaseEvent"));
    Files.writeString(events.resolve("b-second.json"), """
        [{"ID": "b", "CaseTypeID": "TEST", "Name": "Second"}]
        """);
    Files.writeString(events.resolve("a-first.json"), """
        [{"ID": "a", "CaseTypeID": "TEST", "Name": "First"}]
        """);

    ConfigBuilderImpl<TestCase, TestState, TestRole> builder = builder();
    configWithTrailingSlash("TEST").configure(builder);
    assertThat(builder.build().getEvents()).containsKeys("a", "b");
  }

  @Test
  void treatsMissingStateFolderAsEmpty() throws IOException {
    writeCaseType("TEST", "JUR");
    Files.writeString(definitions.resolve("CaseEvent.json"), """
        [{"ID": "view", "CaseTypeID": "TEST", "Name": "View"}]
        """);

    ConfigBuilderImpl<TestCase, TestState, TestRole> builder = builder();
    config("TEST").configure(builder);
    assertThat(builder.build().getEvents()).containsKey("view");
  }

  @Test
  void failsWhenCaseTypeRowIsMissing() throws IOException {
    Files.writeString(definitions.resolve("CaseType.json"), """
        [{"ID": "OTHER", "JurisdictionID": "JUR"}]
        """);
    Files.writeString(definitions.resolve("CaseEvent.json"), """
        [{"ID": "view", "CaseTypeID": "TEST", "Name": "View"}]
        """);

    ConfigBuilderImpl<TestCase, TestState, TestRole> builder = builder();
    assertThatThrownBy(() -> config("TEST").configure(builder))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("No JSON CaseType row found for TEST");
  }

  @Test
  void failsWhenRequiredFolderHasNoJson() throws IOException {
    writeCaseType("TEST", "JUR");
    Files.createDirectory(definitions.resolve("CaseEvent"));

    ConfigBuilderImpl<TestCase, TestState, TestRole> builder = builder();
    assertThatThrownBy(() -> config("TEST").configure(builder))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("No JSON files found");
  }

  @Test
  void exposesCaseTypeAndHighestPrecedenceOrder() {
    JsonBackedCCDConfig<TestCase, TestState, TestRole> json = config("TEST");
    assertThat(json.caseTypeIds()).containsExactly("TEST");
    assertThat(json.getOrder()).isEqualTo(Integer.MIN_VALUE);
  }

  private JsonBackedCCDConfig<TestCase, TestState, TestRole> config(String caseTypeId) {
    return new JsonBackedCCDConfig<>(support, caseTypeId, jsonRoot) {};
  }

  private JsonBackedCCDConfig<TestCase, TestState, TestRole> configWithTrailingSlash(String caseTypeId) {
    String root = jsonRoot.endsWith("/") ? jsonRoot : jsonRoot + "/";
    return new JsonBackedCCDConfig<>(support, caseTypeId, root) {};
  }

  private void writeCaseType(String id, String jurisdictionId) throws IOException {
    Files.writeString(definitions.resolve("CaseType.json"), """
        [{"ID": "%s", "JurisdictionID": "%s"}]
        """.formatted(id, jurisdictionId));
  }

  private static ConfigBuilderImpl<TestCase, TestState, TestRole> builder() {
    ResolvedCCDConfig<TestCase, TestState, TestRole> resolved = new ResolvedCCDConfig<>(
        TestCase.class, TestState.class, TestRole.class, Maps.newHashMap(),
        ImmutableSet.copyOf(TestState.values()));
    return new ConfigBuilderImpl<>(resolved);
  }

  static final class TestCase {}

  enum TestState {
    OPEN
  }

  enum TestRole implements HasRole {
    USER;

    @Override
    public String getRole() {
      return "user";
    }

    @Override
    public String getCaseTypePermissions() {
      return "CRUD";
    }
  }
}
