package uk.gov.hmcts.ccd.sdk.impl;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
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

  private DefinitionRegistry registry() {
    return new DefinitionRegistry(new DefinitionMapperConfiguration().definitionMapper(), snapshotDirectory.toFile());
  }
}
