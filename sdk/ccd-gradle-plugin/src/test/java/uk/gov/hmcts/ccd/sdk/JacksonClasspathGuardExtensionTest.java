package uk.gov.hmcts.ccd.sdk;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;
import uk.gov.hmcts.ccd.sdk.JacksonClasspathGuardExtension.JacksonClasspathGuardOptions;

public class JacksonClasspathGuardExtensionTest {

  @Test
  public void configuresAllowListsAndIgnoredSourceSets() {
    JacksonClasspathGuardExtension extension = new JacksonClasspathGuardExtension();
    extension.jackson2ClasspathGuard(options -> {
      options.setFirstPartyGroups(List.of("uk.gov.hmcts", "com.example"));
      options.setAllowedSourceFiles(List.of("src/main/java/Allowed.java"));
      options.setAllowedClasses(List.of("component|sample.Allowed"));
      options.setAllowedComponents(List.of("component"));
      options.setIgnoredSourceSets(List.of("functionalTest"));
    });

    JacksonClasspathGuardOptions options = extension.getJackson2ClasspathGuard();
    assertEquals(List.of("uk.gov.hmcts", "com.example"), options.getFirstPartyGroups());
    assertEquals(List.of("src/main/java/Allowed.java"), options.getAllowedSourceFiles());
    assertEquals(List.of("component|sample.Allowed"), options.getAllowedClasses());
    assertEquals(List.of("component"), options.getAllowedComponents());
    assertEquals(List.of("functionalTest"), options.getIgnoredSourceSets());
    assertTrue(options.getFirstPartyGroups().contains("uk.gov.hmcts"));
  }
}
