package uk.gov.hmcts.ccd.sdk;

import static org.junit.Assert.assertNotNull;


import org.gradle.api.Project;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.Test;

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
  }

}
