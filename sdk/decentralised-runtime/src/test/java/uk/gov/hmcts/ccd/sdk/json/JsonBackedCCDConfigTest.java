package uk.gov.hmcts.ccd.sdk.json;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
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
  void loadsOptionalStateFromSingleJsonFile() throws IOException {
    writeCaseType("TEST", "JUR");
    Files.writeString(definitions.resolve("CaseEvent.json"), """
        [{"ID": "view", "CaseTypeID": "TEST", "Name": "View"}]
        """);
    Files.writeString(definitions.resolve("State.json"), """
        [{"ID": "OPEN", "CaseTypeID": "TEST", "Name": "Open"}]
        """);

    ConfigBuilderImpl<TestCase, TestState, TestRole> builder = builder();
    config("TEST").configure(builder);
    assertThat(builder.build().labelForState("OPEN")).contains("Open");
  }

  @Test
  void ignoresNonJsonFilesWhenReadingDirectory() throws IOException {
    writeCaseType("TEST", "JUR");
    Path events = Files.createDirectory(definitions.resolve("CaseEvent"));
    Files.writeString(events.resolve("notes.txt"), "ignore me");
    Files.writeString(events.resolve("view.json"), """
        [{"ID": "view", "CaseTypeID": "TEST", "Name": "View"}]
        """);

    ConfigBuilderImpl<TestCase, TestState, TestRole> builder = builder();
    config("TEST").configure(builder);
    assertThat(builder.build().getEvents()).containsKey("view");
  }

  @Test
  void readsFolderPathThatIsItselfAJsonFile() throws IOException {
    writeCaseType("TEST", "JUR");
    Files.writeString(definitions.resolve("CaseEvent"), """
        [{"ID": "view", "CaseTypeID": "TEST", "Name": "View"}]
        """);

    ConfigBuilderImpl<TestCase, TestState, TestRole> builder = builder();
    config("TEST").configure(builder);
    assertThat(builder.build().getEvents()).containsKey("view");
  }

  @Test
  void failsWhenFolderResourceCannotBeInspected() throws IOException {
    ResourceLoader loader = mock(ResourceLoader.class);
    Resource broken = mock(Resource.class);
    when(broken.exists()).thenReturn(true);
    when(broken.isFile()).thenReturn(true);
    when(broken.getDescription()).thenReturn("broken-folder");
    when(broken.getFile()).thenThrow(new IOException("nope"));
    when(loader.getResource(anyString())).thenReturn(broken);
    support = new JsonCCDConfigSupport(loader, new ObjectMapper(), mock(JsonCallbackBridge.class));
    jsonRoot = "file:/definitions";

    ConfigBuilderImpl<TestCase, TestState, TestRole> builder = builder();
    assertThatThrownBy(() -> config("TEST").configure(builder))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Unable to inspect broken-folder")
        .hasCauseInstanceOf(IOException.class);
  }

  @Test
  void fallsBackToJsonFileWhenFolderResourceIsNotAFile() throws IOException {
    writeCaseType("TEST", "JUR");
    Files.writeString(definitions.resolve("CaseEvent.json"), """
        [{"ID": "view", "CaseTypeID": "TEST", "Name": "View"}]
        """);

    ResourceLoader loader = mock(ResourceLoader.class);
    Resource nonFileFolder = mock(Resource.class);
    when(nonFileFolder.exists()).thenReturn(true);
    when(nonFileFolder.isFile()).thenReturn(false);
    DefaultResourceLoader files = new DefaultResourceLoader();
    when(loader.getResource(anyString())).thenAnswer(invocation -> {
      String location = invocation.getArgument(0);
      if (location.endsWith("/CaseEvent") || location.endsWith("CaseEvent")) {
        return nonFileFolder;
      }
      return files.getResource(location);
    });
    support = new JsonCCDConfigSupport(loader, new ObjectMapper(), mock(JsonCallbackBridge.class));

    ConfigBuilderImpl<TestCase, TestState, TestRole> builder = builder();
    config("TEST").configure(builder);
    assertThat(builder.build().getEvents()).containsKey("view");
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
