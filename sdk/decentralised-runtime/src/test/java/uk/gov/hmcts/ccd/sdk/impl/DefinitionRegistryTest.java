package uk.gov.hmcts.ccd.sdk.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import uk.gov.hmcts.ccd.sdk.config.DefinitionMapperConfiguration;

class DefinitionRegistryTest {

  @TempDir
  Path snapshotDirectory;

  private final Logger logger = (Logger) LoggerFactory.getLogger(DefinitionRegistry.class);
  private final ListAppender<ILoggingEvent> logs = new ListAppender<>();

  @BeforeEach
  void captureLogs() {
    logs.start();
    logger.addAppender(logs);
  }

  @AfterEach
  void stopCapturingLogs() {
    logger.detachAppender(logs);
  }

  @Test
  void findsADefinitionFromItsSnapshot() throws IOException {
    Files.writeString(snapshotDirectory.resolve("ET_EnglandWales.json"), "{}");

    var registry = registry();

    assertThat(registry.find("ET_EnglandWales")).isPresent();
    assertThat(registry.find("ET_Scotland")).isEmpty();
  }

  @Test
  void looksForSnapshotsOnceWhenThereAreNone() throws IOException {
    var registry = registry();

    for (int i = 0; i < 5; i++) {
      assertThat(registry.find("PCS")).isEmpty();
    }
    // A snapshot written after the first lookup is not picked up, so the directory was not scanned again.
    Files.writeString(snapshotDirectory.resolve("PCS.json"), "{}");

    assertThat(registry.find("PCS")).isEmpty();
    assertThat(logs.list)
        .extracting(ILoggingEvent::getFormattedMessage)
        .filteredOn(message -> message.contains("no definition snapshots found"))
        .hasSize(1);
  }

  @Test
  void readsTheSnapshotsOnTheClasspathWhenTheLocationSaysSo() {
    contextRunner()
        .withPropertyValues("ccd.definition-snapshots.location=classpath:definition-registry-test")
        .run(context -> assertThat(context.getBean(DefinitionRegistry.class).find("TEST_CASE_TYPE"))
            .hasValueSatisfying(definition -> assertThat(definition.getId()).isEqualTo("TEST_CASE_TYPE")));
  }

  @Test
  void findsNothingAtALocationThatDoesNotExist() {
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

  private DefinitionRegistry registry() {
    return new DefinitionRegistry(new DefinitionMapperConfiguration().definitionMapper(), snapshotDirectory.toFile());
  }

  private ApplicationContextRunner contextRunner() {
    var mapper = new DefinitionMapperConfiguration().definitionMapper();
    return new ApplicationContextRunner()
        .withBean("ccd_mapper", ObjectMapper.class, () -> mapper)
        .withUserConfiguration(DefinitionRegistry.class);
  }
}
