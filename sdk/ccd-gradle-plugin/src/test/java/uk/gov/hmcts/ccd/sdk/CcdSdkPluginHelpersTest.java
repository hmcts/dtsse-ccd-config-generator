package uk.gov.hmcts.ccd.sdk;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Files;
import org.gradle.api.Project;
import org.gradle.api.artifacts.component.BuildIdentifier;
import org.gradle.api.artifacts.component.ComponentArtifactIdentifier;
import org.gradle.api.artifacts.component.ComponentIdentifier;
import org.gradle.api.artifacts.component.ModuleComponentIdentifier;
import org.gradle.api.artifacts.component.ProjectComponentIdentifier;
import org.gradle.api.artifacts.result.ResolvedArtifactResult;
import org.gradle.api.artifacts.result.ResolvedVariantResult;
import org.gradle.api.component.Artifact;
import org.gradle.api.internal.artifacts.DefaultModuleIdentifier;
import org.gradle.api.tasks.SourceSetContainer;
import org.gradle.internal.component.external.model.DefaultModuleComponentIdentifier;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Covers private artifact-selection helpers still missed in aggregate JaCoCo reports. */
public class CcdSdkPluginHelpersTest {

  @Rule
  public final TemporaryFolder temp = new TemporaryFolder();

  @Test
  public void artifactMetadataFormatsProjectModuleAndOtherIdentifiers() throws Exception {
    Method artifactMetadata = CcdSdkPlugin.class.getDeclaredMethod(
        "artifactMetadata", ResolvedArtifactResult.class);
    artifactMetadata.setAccessible(true);
    Method stable = CcdSdkPlugin.class.getDeclaredMethod(
        "stableArtifactMetadata", ResolvedArtifactResult.class);
    stable.setAccessible(true);

    ResolvedArtifactResult projectArtifact = artifact("lib.jar", projectIdentifier(":lib"));
    assertEquals("PROJECT\tproject(:lib)\t", artifactMetadata.invoke(null, projectArtifact));
    assertEquals("PROJECT\tproject(:lib)\t\tlib.jar", stable.invoke(null, projectArtifact));

    ModuleComponentIdentifier moduleId = DefaultModuleComponentIdentifier.newId(
        DefaultModuleIdentifier.newId("com.example", "widget"), "1.2.3");
    ResolvedArtifactResult moduleArtifact = artifact("widget-1.2.3.jar", moduleId);
    assertEquals("MODULE\tcom.example:widget:1.2.3\tcom.example",
        artifactMetadata.invoke(null, moduleArtifact));

    ResolvedArtifactResult otherArtifact = artifact("local.jar", () -> "local-file");
    assertEquals("OTHER\tlocal-file\t", artifactMetadata.invoke(null, otherArtifact));
  }

  @Test
  public void isCurrentProjectMatchesBuildTreePath() throws Exception {
    Method isCurrentProject = CcdSdkPlugin.class.getDeclaredMethod(
        "isCurrentProject", ComponentIdentifier.class, Project.class);
    isCurrentProject.setAccessible(true);

    Project project = ProjectBuilder.builder().withName("app").build();
    ProjectComponentIdentifier matching = projectIdentifier(project.getBuildTreePath());
    ProjectComponentIdentifier other = projectIdentifier(":other");
    ComponentIdentifier module = DefaultModuleComponentIdentifier.newId(
        DefaultModuleIdentifier.newId("com.example", "widget"), "1.0");

    assertTrue((Boolean) isCurrentProject.invoke(null, matching, project));
    assertFalse((Boolean) isCurrentProject.invoke(null, other, project));
    assertFalse((Boolean) isCurrentProject.invoke(null, module, project));
  }

  @Test
  public void isCurrentProjectOutputRecognisesSourceSetOutputDirs() throws Exception {
    Method isCurrentProjectOutput = CcdSdkPlugin.class.getDeclaredMethod(
        "isCurrentProjectOutput", File.class, SourceSetContainer.class);
    isCurrentProjectOutput.setAccessible(true);

    Project project = ProjectBuilder.builder().build();
    project.getPlugins().apply("java");
    SourceSetContainer sourceSets = project.getExtensions().getByType(SourceSetContainer.class);
    File classesDir = sourceSets.getByName("main").getOutput().getClassesDirs().getFiles()
        .iterator().next();
    Files.createDirectories(classesDir.toPath());

    assertTrue((Boolean) isCurrentProjectOutput.invoke(null, classesDir, sourceSets));
    assertFalse((Boolean) isCurrentProjectOutput.invoke(null, temp.newFile("external.jar"), sourceSets));
  }

  @Test
  public void resolvedRuntimeArtifactsFiltersProjectOutputsAndDeduplicates() throws Exception {
    Method resolvedRuntimeArtifacts = CcdSdkPlugin.class.getDeclaredMethod(
        "resolvedRuntimeArtifacts",
        Project.class,
        java.util.Collection.class,
        SourceSetContainer.class);
    resolvedRuntimeArtifacts.setAccessible(true);

    Project project = ProjectBuilder.builder().withProjectDir(temp.getRoot()).build();
    project.getPlugins().apply("java");
    SourceSetContainer sourceSets = project.getExtensions().getByType(SourceSetContainer.class);

    File externalJar = temp.newFile("external-lib.jar");
    File duplicateJar = temp.newFile("duplicate-lib.jar");
    project.getDependencies().add("implementation", project.files(externalJar, duplicateJar, externalJar));

    @SuppressWarnings("unchecked")
    java.util.List<ResolvedArtifactResult> results =
        (java.util.List<ResolvedArtifactResult>) resolvedRuntimeArtifacts.invoke(
            null, project, java.util.List.of(sourceSets.getByName("main")), sourceSets);

    assertFalse(results.isEmpty());
    long externalCount = results.stream()
        .filter(result -> result.getFile().getName().equals("external-lib.jar"))
        .count();
    assertEquals(1, externalCount);
    assertTrue(results.stream().anyMatch(result -> result.getFile().getName().equals("duplicate-lib.jar")));
    assertTrue(results.stream().noneMatch(result ->
        sourceSets.getByName("main").getOutput().getFiles().contains(result.getFile())));
  }

  @Test
  public void classpathGuardArtifactProvidersResolveThroughRegisterMethod() throws Exception {
    // Avoid applying hmcts.ccd.sdk (it adds unresolvable external modules in unit tests).
    Project project = ProjectBuilder.builder().withProjectDir(temp.newFolder("provider-project")).build();
    project.getPlugins().apply("java");
    File lib = temp.newFile("provider-lib.jar");
    project.getDependencies().add("implementation", project.files(lib));

    SourceSetContainer sourceSets = project.getExtensions().getByType(SourceSetContainer.class);
    JacksonClasspathGuardExtension extension = project.getExtensions()
        .create("ccdSdk", JacksonClasspathGuardExtension.class);
    extension.getJackson2ClasspathGuard().getIgnoredSourceSets().add("test");

    Method register = CcdSdkPlugin.class.getDeclaredMethod(
        "registerJacksonCompatibilityChecks",
        Project.class,
        SourceSetContainer.class,
        JacksonClasspathGuardExtension.class);
    register.setAccessible(true);
    register.invoke(new CcdSdkPlugin(), project, sourceSets, extension);

    JacksonClasspathCompatibilityCheck classpathCheck =
        (JacksonClasspathCompatibilityCheck) project.getTasks().getByName("jackson2ClasspathGuard");

    assertFalse(classpathCheck.getDependencyArtifacts().getFiles().isEmpty());
    assertNotNull(classpathCheck.getArtifactMetadata().get());
    assertNotNull(classpathCheck.getArtifactMetadataByPath().get());
    assertTrue(classpathCheck.getArtifactMetadataByPath().get().values().stream()
        .anyMatch(metadata -> metadata.contains("provider-lib.jar") || metadata.contains("OTHER")
            || metadata.contains("MODULE") || metadata.contains("PROJECT")));
    assertTrue(classpathCheck.getJavaVersion().get() >= 8);
  }

  private static ProjectComponentIdentifier projectIdentifier(String buildTreePath) {
    return new ProjectComponentIdentifier() {
      @Override
      public BuildIdentifier getBuild() {
        return null;
      }

      @Override
      public String getProjectPath() {
        return buildTreePath;
      }

      @Override
      public String getBuildTreePath() {
        return buildTreePath;
      }

      @Override
      public String getProjectName() {
        return "project";
      }

      @Override
      public String getDisplayName() {
        return "project " + buildTreePath;
      }
    };
  }

  private ResolvedArtifactResult artifact(String name, ComponentIdentifier identifier)
      throws Exception {
    File file = temp.newFile(name);
    ComponentArtifactIdentifier artifactId = new ComponentArtifactIdentifier() {
      @Override
      public ComponentIdentifier getComponentIdentifier() {
        return identifier;
      }

      @Override
      public String getDisplayName() {
        return name;
      }
    };
    return new ResolvedArtifactResult() {
      @Override
      public File getFile() {
        return file;
      }

      @Override
      public ResolvedVariantResult getVariant() {
        return null;
      }

      @Override
      public ComponentArtifactIdentifier getId() {
        return artifactId;
      }

      @Override
      public Class<? extends Artifact> getType() {
        return Artifact.class;
      }
    };
  }
}