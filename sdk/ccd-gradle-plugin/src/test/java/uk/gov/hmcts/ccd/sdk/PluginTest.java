package uk.gov.hmcts.ccd.sdk;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.gradle.api.Project;
import org.gradle.api.artifacts.repositories.MavenArtifactRepository;
import org.gradle.api.internal.project.ProjectInternal;
import org.gradle.api.tasks.compile.JavaCompile;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.Test;
import uk.gov.hmcts.ccd.sdk.CcdSdkPlugin.CCDConfig;

public class PluginTest {
  @Test
  public void pluginRegistersATask() {
    Project project = ProjectBuilder.builder().build();
    project.getPlugins().apply("hmcts.ccd.sdk");

    assertNotNull(project.getTasks().findByName("generateCCDConfig"));
  }

  @Test
  public void pluginRegistersJacksonCompatibilityGuards() {
    Project project = ProjectBuilder.builder().build();
    project.getPlugins().apply("java");
    project.getPlugins().apply("hmcts.ccd.sdk");

    assertNotNull(project.getTasks().findByName("jackson2CompatibilityGuard"));
    assertNotNull(project.getTasks().findByName("jackson2ClasspathGuard"));
    assertTrue(project.getTasks().getByName("check").getDependsOn().stream()
        .anyMatch(dep -> dep.toString().contains("jackson2CompatibilityGuard")
            || dep.toString().contains("jackson2ClasspathGuard")
            || dep.toString().contains("jackson2")));
    assertFalse(project.getTasks().withType(JavaCompile.class).isEmpty());
  }

  @Test
  public void afterEvaluateAddsAzureRepoAndOptionalDependencies() {
    Project project = ProjectBuilder.builder().build();
    project.getPlugins().apply("java");
    project.getPlugins().apply("hmcts.ccd.sdk");

    CCDConfig config = project.getExtensions().getByType(CCDConfig.class);
    config.setDecentralised(true);
    config.setRuntimeIndexing(true);
    config.setCaseEventServiceBus(true);
    config.setRootPackage("uk.gov.hmcts.example");
    config.setCaseType("EXAMPLE");

    ((ProjectInternal) project).evaluate();

    assertEquals("uk.gov.hmcts.example", config.getRootPackage());
    assertEquals("EXAMPLE", config.getCaseType());
    assertTrue(config.isDecentralised());
    assertTrue(config.isRuntimeIndexing());
    assertTrue(config.isCaseEventServiceBus());
    assertTrue(project.getRepositories().stream().anyMatch(repo ->
        repo instanceof MavenArtifactRepository maven
            && maven.getUrl().toString().contains("pkgs.dev.azure.com/hmcts")));
    assertTrue(project.getConfigurations().getByName("implementation").getDependencies().stream()
        .anyMatch(dep -> "decentralised-runtime".equals(dep.getName())
            || "ccd-runtime-indexing".equals(dep.getName())
            || "ccd-servicebus-support".equals(dep.getName())
            || "elasticsearch-java".equals(dep.getName())));
    assertEquals("decentralised", project.getExtensions().getExtraProperties().get("cftlib.datastore"));
  }

  @Test
  public void afterEvaluateSkipsDuplicateAzureRepo() {
    Project project = ProjectBuilder.builder().build();
    project.getPlugins().apply("java");
    project.getRepositories().maven(repo -> {
      repo.setUrl("https://pkgs.dev.azure.com/hmcts/Artifacts/_packaging/hmcts-lib/maven/v1");
      repo.setName("existing");
    });
    project.getPlugins().apply("hmcts.ccd.sdk");
    ((ProjectInternal) project).evaluate();

    long azureRepos = project.getRepositories().stream()
        .filter(repo -> repo instanceof MavenArtifactRepository maven
            && maven.getUrl().toString().contains("pkgs.dev.azure.com/hmcts"))
        .count();
    assertEquals(1, azureRepos);
  }

  @Test
  public void decentralisedWithoutRuntimeIndexingRegistersCftlibHook() {
    Project project = ProjectBuilder.builder().build();
    project.getPlugins().apply("java");
    project.getPlugins().apply("hmcts.ccd.sdk");

    CCDConfig config = project.getExtensions().getByType(CCDConfig.class);
    config.setDecentralised(true);
    // runtimeIndexing stays false: should register withPlugin for cftlibImplementation
    ((ProjectInternal) project).evaluate();

    assertTrue(config.isDecentralised());
    assertFalse(config.isRuntimeIndexing());
    assertTrue(project.getConfigurations().getByName("implementation").getDependencies().stream()
        .anyMatch(dep -> "decentralised-runtime".equals(dep.getName())));
    assertFalse(project.getConfigurations().getByName("implementation").getDependencies().stream()
        .anyMatch(dep -> "ccd-runtime-indexing".equals(dep.getName())));
    assertEquals("decentralised", project.getExtensions().getExtraProperties().get("cftlib.datastore"));
  }

  @Test
  public void decentralisedSkipsIndexingHookWhenRuntimeDependencyPresent() {
    Project project = ProjectBuilder.builder().build();
    project.getPlugins().apply("java");
    project.getPlugins().apply("hmcts.ccd.sdk");
    project.getDependencies().add("implementation", "com.github.hmcts:ccd-runtime-indexing:DEV-SNAPSHOT");

    CCDConfig config = project.getExtensions().getByType(CCDConfig.class);
    config.setDecentralised(true);
    ((ProjectInternal) project).evaluate();

    assertFalse(config.isRuntimeIndexing());
    long indexingDeps = project.getConfigurations().getByName("implementation").getDependencies().stream()
        .filter(dep -> "ccd-runtime-indexing".equals(dep.getName()))
        .count();
    assertEquals(1, indexingDeps);
  }

  @Test
  public void caseEventServiceBusAloneAddsServiceBusDependency() {
    Project project = ProjectBuilder.builder().build();
    project.getPlugins().apply("java");
    project.getPlugins().apply("hmcts.ccd.sdk");

    CCDConfig config = project.getExtensions().getByType(CCDConfig.class);
    config.setCaseEventServiceBus(true);
    ((ProjectInternal) project).evaluate();

    assertTrue(config.isCaseEventServiceBus());
    assertFalse(config.isDecentralised());
    assertTrue(project.getConfigurations().getByName("implementation").getDependencies().stream()
        .anyMatch(dep -> "ccd-servicebus-support".equals(dep.getName())));
  }

  @Test
  public void generateCcdConfigDoFirstCopiesExtensionIntoArgs() {
    Project project = ProjectBuilder.builder().build();
    project.getPlugins().apply("java");
    project.getPlugins().apply("hmcts.ccd.sdk");

    CCDConfig config = project.getExtensions().getByType(CCDConfig.class);
    config.setRootPackage("uk.gov.hmcts.example");
    config.setCaseType("EXAMPLE");
    config.getConfigDir().set(project.getLayout().getBuildDirectory().dir("ccd-config"));

    org.gradle.api.tasks.JavaExec generate =
        (org.gradle.api.tasks.JavaExec) project.getTasks().getByName("generateCCDConfig");
    // Only run doFirst (sets args); skip the JavaExec action which resolves runtimeClasspath.
    generate.getActions().get(0).execute(generate);
    assertEquals(3, generate.getArgs().size());
    assertTrue(generate.getArgs().get(0).endsWith("ccd-config"));
    assertEquals("uk.gov.hmcts.example", generate.getArgs().get(1));
    assertEquals("EXAMPLE", generate.getArgs().get(2));
  }

  @Test
  public void afterEvaluateKeepsDefaultsWithoutOptionalFlags() {
    Project project = ProjectBuilder.builder().build();
    project.getPlugins().apply("java");
    project.getPlugins().apply("hmcts.ccd.sdk");

    CCDConfig config = project.getExtensions().getByType(CCDConfig.class);
    ((ProjectInternal) project).evaluate();

    assertEquals("uk.gov.hmcts", config.getRootPackage());
    assertEquals("", config.getCaseType());
    assertFalse(config.isDecentralised());
    assertFalse(config.isRuntimeIndexing());
    assertFalse(config.isCaseEventServiceBus());
    assertFalse(project.getConfigurations().getByName("implementation").getDependencies().stream()
        .anyMatch(dep -> "decentralised-runtime".equals(dep.getName())
            || "ccd-servicebus-support".equals(dep.getName())));
  }

  @Test
  public void jacksonGuardProvidersCanBeResolvedWithoutRuntimeClasspath() {
    Project project = ProjectBuilder.builder().build();
    project.getPlugins().apply("java");
    project.getPlugins().apply("hmcts.ccd.sdk");

    JacksonClasspathGuardExtension extension = project.getExtensions()
        .getByType(JacksonClasspathGuardExtension.class);
    extension.getJackson2ClasspathGuard().getAllowedSourceFiles().add("src/main/java/Example.java");
    extension.getJackson2ClasspathGuard().getFirstPartyGroups().add("uk.gov.hmcts");
    extension.getJackson2ClasspathGuard().getAllowedClasses().add("com.example.Allowed");
    extension.getJackson2ClasspathGuard().getAllowedComponents().add("com.example:lib");

    JacksonCompatibilityCheck sourceCheck = (JacksonCompatibilityCheck) project.getTasks()
        .getByName("jackson2CompatibilityGuard");
    assertFalse(sourceCheck.getScanFiles().isEmpty());
    assertFalse(sourceCheck.getLombokConfigs().isEmpty());
    assertTrue(sourceCheck.getAllowedSourceFiles().get().stream()
        .anyMatch(path -> path.contains("Example.java")));

    JacksonClasspathCompatibilityCheck classpathCheck = (JacksonClasspathCompatibilityCheck) project.getTasks()
        .getByName("jackson2ClasspathGuard");
    assertTrue(classpathCheck.getFirstPartyGroups().get().contains("uk.gov.hmcts"));
    assertTrue(classpathCheck.getAllowedClasses().get().contains("com.example.Allowed"));
    assertTrue(classpathCheck.getAllowedComponents().get().contains("com.example:lib"));
  }

}
