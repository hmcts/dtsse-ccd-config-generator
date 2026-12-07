package uk.gov.hmcts.ccd.sdk;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.gradle.api.Project;
import org.gradle.api.artifacts.repositories.MavenArtifactRepository;
import org.gradle.api.internal.project.ProjectInternal;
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
    assertTrue(project.getTasks().findByName("check").getDependsOn().toString()
        .contains("jackson2CompatibilityGuard")
        || project.getTasks().getByName("check").getDependsOn().stream()
        .anyMatch(dep -> dep.toString().contains("jackson2")));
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

}
