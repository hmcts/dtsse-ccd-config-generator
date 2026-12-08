package uk.gov.hmcts.ccd.sdk;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class JacksonCompatibilityCheckTest {

  @Rule
  public final TemporaryFolder temporaryFolder = new TemporaryFolder();

  private Project project;
  private File projectDir;
  private File reportFile;
  private JacksonCompatibilityCheck task;

  @Before
  public void setUp() throws IOException {
    projectDir = temporaryFolder.getRoot();
    project = ProjectBuilder.builder().withProjectDir(projectDir).build();
    reportFile = temporaryFolder.newFile("jackson-report.txt");
    task = project.getTasks().create("jackson2CompatibilityGuardUnit", JacksonCompatibilityCheck.class);
    task.getProjectDirectory().set(projectDir);
    task.getReportFile().set(reportFile);
    task.getReportOnly().set(false);
    task.getAllowedSourceFiles().set(List.of());
  }

  @Test
  public void passesWhenSourcesAreClean() throws IOException {
    File javaFile = write("src/main/java/Clean.java", """
        import com.fasterxml.jackson.databind.ObjectMapper;
        class Clean {
          // quoted tools.jackson should be ignored
          String note = "tools.jackson.databind.JsonNode";
        }
        """);
    task.getScanFiles().from(javaFile);

    task.verify();

    String report = Files.readString(reportFile.toPath(), StandardCharsets.UTF_8);
    assertTrue(report.contains("0 enforced findings"));
  }

  @Test
  public void failsOnJacksonThreeApiImport() throws IOException {
    File javaFile = write("src/main/java/Model.java", """
        import tools.jackson.databind.annotation.JsonNaming;
        class Model {}
        """);
    task.getScanFiles().from(javaFile);

    try {
      task.verify();
      fail("expected GradleException");
    } catch (GradleException exception) {
      assertTrue(exception.getMessage().contains("Jackson 2 compatibility guard failed"));
    }

    String report = Files.readString(reportFile.toPath(), StandardCharsets.UTF_8);
    assertTrue(report.contains("ERROR src/main/java/Model.java:"));
    assertTrue(report.contains("[JACKSON3_API]"));
  }

  @Test
  public void reportOnlyDoesNotThrowOnFindings() throws IOException {
    File javaFile = write("src/main/java/Model.java", "import tools.jackson.core.JsonParser;\n");
    task.getScanFiles().from(javaFile);
    task.reportOnly(true);

    task.verify();

    String report = Files.readString(reportFile.toPath(), StandardCharsets.UTF_8);
    assertTrue(report.contains("ERROR src/main/java/Model.java:"));
  }

  @Test
  public void allowsConfiguredSourceFiles() throws IOException {
    File javaFile = write("src/main/java/Allowed.java", "import tools.jackson.databind.JsonNode;\n");
    task.getScanFiles().from(javaFile);
    task.getAllowedSourceFiles().set(List.of("src/main/java/Allowed.java"));

    task.verify();

    String report = Files.readString(reportFile.toPath(), StandardCharsets.UTF_8);
    assertTrue(report.contains("ALLOWED src/main/java/Allowed.java:"));
    assertTrue(report.contains("0 enforced findings"));
  }

  @Test
  public void detectsSpringJacksonThreeTypesAndCoordinates() throws IOException {
    File spring = write("src/main/java/SpringModel.java", """
        import org.springframework.boot.jackson.JsonComponent;
        class SpringModel {}
        """);
    File gradle = write("build.gradle", """
        dependencies {
          implementation 'tools.jackson.core:jackson-databind:3.2.0'
          implementation group: 'org.springframework.boot', name: 'spring-boot-starter-jackson'
        }
        """);
    File yaml = write("src/main/resources/application.yml", """
        spring:
          jackson:
            preferred-json-mapper: jackson
        """);
    task.getScanFiles().from(spring, gradle, yaml);

    try {
      task.verify();
      fail("expected GradleException");
    } catch (GradleException exception) {
      assertTrue(exception.getMessage().contains("findings"));
    }

    String report = Files.readString(reportFile.toPath(), StandardCharsets.UTF_8);
    assertTrue(report.contains("[JACKSON3_SPRING]") || report.contains("JsonComponent"));
    assertTrue(report.contains("[JACKSON3_API]"));
    assertTrue(report.contains("[JACKSON3_CONFIG]") || report.contains("preferred-json-mapper"));
  }

  @Test
  public void detectsJacksonizedConfiguredForJacksonThree() throws IOException {
    write("lombok.config", """
        lombok.jacksonized.jacksonVersion += 3
        config.stopBubbling = true
        """);
    File javaFile = write("src/main/java/Bean.java", """
        import lombok.extern.jackson.Jacksonized;
        @Jacksonized
        class Bean {}
        """);
    task.getScanFiles().from(javaFile);
    task.getLombokConfigs().from(new File(projectDir, "lombok.config"));

    try {
      task.verify();
      fail("expected GradleException");
    } catch (GradleException exception) {
      assertTrue(exception.getMessage().contains("findings"));
    }

    String report = Files.readString(reportFile.toPath(), StandardCharsets.UTF_8);
    assertTrue(report.contains("[JACKSONIZED_CONFIG]"));
  }

  @Test
  public void jacksonizedIgnoresLombokConfigThatUsesImport() throws IOException {
    write("lombok.config", """
        import lombok.config.ConfigKey
        lombok.jacksonized.jacksonVersion += 3
        """);
    File javaFile = write("src/main/java/Imported.java", """
        import lombok.extern.jackson.Jacksonized;
        @Jacksonized
        class Imported {}
        """);
    task.getScanFiles().from(javaFile);

    task.verify();

    String report = Files.readString(reportFile.toPath(), StandardCharsets.UTF_8);
    assertTrue(report.contains("0 enforced findings"));
  }

  @Test
  public void jacksonizedHonoursClearAndVersionRemoval() throws IOException {
    write("lombok.config", """
        lombok.jacksonized.jacksonVersion += 3
        lombok.jacksonized.jacksonVersion -= 3
        clear lombok.jacksonized.jacksonVersion
        lombok.jacksonized.jacksonVersion += 2
        config.stopBubbling = true
        """);
    File javaFile = write("src/main/java/Cleared.java", """
        import lombok.extern.jackson.Jacksonized;
        @Jacksonized
        class Cleared {}
        """);
    task.getScanFiles().from(javaFile);

    task.verify();

    String report = Files.readString(reportFile.toPath(), StandardCharsets.UTF_8);
    assertTrue(report.contains("0 enforced findings"));
  }

  @Test
  public void sourceTreeExcludesBuildAndNodeModules() throws IOException {
    write("src/main/java/Keep.java", "class Keep {}\n");
    write("build/generated/Skip.java", "import tools.jackson.databind.ObjectMapper;\n");
    write("node_modules/pkg/Skip.java", "import tools.jackson.databind.ObjectMapper;\n");

    var tree = JacksonCompatibilityCheck.sourceTree(project, projectDir);
    List<String> paths = tree.getFiles().stream()
        .map(file -> projectDir.toPath().relativize(file.toPath()).toString().replace(File.separatorChar, '/'))
        .toList();

    assertTrue(paths.stream().anyMatch(path -> path.endsWith("Keep.java")));
    assertFalse(paths.stream().anyMatch(path -> path.contains("build/")));
    assertFalse(paths.stream().anyMatch(path -> path.contains("node_modules/")));
  }

  @Test
  public void flattenYamlRewritesNestedKeys() {
    String flattened = JacksonCompatibilityCheck.flattenYaml("""
        spring:
          jackson:
            preferred-json-mapper: jackson
        ---
        other: value
        """);

    assertTrue(flattened.contains("spring.jackson.preferred-json-mapper:"));
    assertTrue(flattened.contains("other: value"));
  }

  @Test
  public void flattenYamlHandlesQuotedKeysAndSiblingIndentPop() {
    String flattened = JacksonCompatibilityCheck.flattenYaml("""
        parent:
          'child.key': nested
          "other-child": value
        sibling: top
        """);

    assertTrue(flattened.contains("parent.child.key:"));
    assertTrue(flattened.contains("parent.other-child:"));
    assertTrue(flattened.contains("sibling: top"));
    assertFalse(flattened.contains("parent.sibling:"));
  }

  @Test
  public void reportsAbsolutePathWhenFileIsOutsideProjectDirectory() throws IOException {
    File outside = temporaryFolder.newFolder("outside-root");
    File javaFile = new File(outside, "External.java");
    Files.writeString(javaFile.toPath(), "import tools.jackson.databind.JsonNode;\n", StandardCharsets.UTF_8);
    task.getProjectDirectory().set(new File(projectDir, "does-not-contain-file"));
    task.getScanFiles().from(javaFile);

    try {
      task.verify();
      fail("expected GradleException");
    } catch (GradleException exception) {
      assertTrue(exception.getMessage().contains("findings"));
    }

    String report = Files.readString(reportFile.toPath(), StandardCharsets.UTF_8);
    assertTrue(report.contains("ERROR "));
    assertTrue(report.contains("External.java:"));
  }

  @Test
  public void ancestorConfigsWalksParents() throws IOException {
    File nested = temporaryFolder.newFolder("a", "b");
    File config = new File(nested.getParentFile(), "lombok.config");
    Files.writeString(config.toPath(), "config.stopBubbling = true\n");

    List<File> configs = JacksonCompatibilityCheck.ancestorConfigs(nested);

    assertTrue(configs.contains(config));
  }

  private File write(String relativePath, String contents) throws IOException {
    File file = new File(projectDir, relativePath);
    Files.createDirectories(file.getParentFile().toPath());
    Files.writeString(file.toPath(), contents, StandardCharsets.UTF_8);
    return file;
  }
}
