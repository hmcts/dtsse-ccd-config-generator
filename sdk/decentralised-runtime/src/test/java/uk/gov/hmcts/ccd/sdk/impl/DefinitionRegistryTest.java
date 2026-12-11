package uk.gov.hmcts.ccd.sdk.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import uk.gov.hmcts.ccd.sdk.config.DefinitionMapperConfiguration;

class DefinitionRegistryTest {

  private static final ObjectMapper MAPPER = new DefinitionMapperConfiguration().definitionMapper();

  @TempDir
  Path snapshotDirectory;

  @Test
  void readsTheSnapshotsInADirectory() throws IOException {
    Files.writeString(snapshotDirectory.resolve("ET_EnglandWales.json"), "{\"id\": \"ET_EnglandWales\"}");

    var registry = new DefinitionRegistry(MAPPER, snapshotDirectory.toFile());

    assertThat(registry.find("ET_EnglandWales")).hasValueSatisfying(
        definition -> assertThat(definition.getId()).isEqualTo("ET_EnglandWales"));
    assertThat(registry.find("Other")).isEmpty();
  }

  @Test
  void readsTheSnapshotsOnTheClasspathWhenTheLocationSaysSo() {
    contextRunner()
        .withPropertyValues("ccd.definition-snapshots.location=classpath:definition-registry-test")
        .run(context -> assertThat(context.getBean(DefinitionRegistry.class).find("TEST_CASE_TYPE"))
            .hasValueSatisfying(definition -> assertThat(definition.getId()).isEqualTo("TEST_CASE_TYPE")));
  }

  @Test
  void findsNothingWhereThereAreNoSnapshots() {
    contextRunner()
        .withPropertyValues("ccd.definition-snapshots.location=classpath:no-such-snapshots/")
        .run(context -> {
          var registry = context.getBean(DefinitionRegistry.class);
          assertThat(registry.loadDefinitions()).isEmpty();
          assertThatThrownBy(registry::requireDefinitions)
              .hasMessageContaining("no definition snapshots were found in classpath:no-such-snapshots/")
              .hasMessageContaining("Set ccd.definition-snapshots.location");
        });
  }

  @Test
  void readsWhereCftlibWritesThemByDefault() {
    contextRunner().run(context -> assertThat(context.getBean(DefinitionRegistry.class))
        .extracting("location")
        .isEqualTo("file:build/cftlib/definition-snapshots/"));
  }

  private ApplicationContextRunner contextRunner() {
    return new ApplicationContextRunner()
        .withBean("ccd_mapper", ObjectMapper.class, () -> MAPPER)
        .withUserConfiguration(DefinitionRegistry.class);
  }
}
