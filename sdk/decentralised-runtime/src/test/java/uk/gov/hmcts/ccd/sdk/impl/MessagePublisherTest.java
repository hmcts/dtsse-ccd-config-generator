package uk.gov.hmcts.ccd.sdk.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import uk.gov.hmcts.ccd.config.MessagingPropertiesAutoConfiguration;
import uk.gov.hmcts.ccd.sdk.config.DefinitionMapperConfiguration;
import uk.gov.hmcts.reform.ccd.client.model.CaseDetails;

class MessagePublisherTest {

  @TempDir
  Path snapshotDirectory;

  @Test
  void failsStartupWithoutSnapshotsWhenMessagingIsNotTurnedOff() {
    startupCheckOn().run(context -> assertThat(context)
        .hasFailed()
        .getFailure()
        .rootCause()
        .hasMessageContaining("CCD messaging is enabled but no definition snapshots were found")
        .hasMessageContaining("Set ccd.messaging.enabled=false"));
  }

  @Test
  void startsWithSnapshotsWhenMessagingIsNotTurnedOff() throws IOException {
    Files.writeString(snapshotDirectory.resolve("ET_EnglandWales.json"), "{}");

    startupCheckOn().run(context -> {
      assertThat(context).hasNotFailed();
      assertThat(context).hasSingleBean(MessagePublisher.class);
    });
  }

  @Test
  void publishesNothingWhenMessagingIsDisabled() {
    contextRunner()
        .withPropertyValues("ccd.messaging.enabled=false")
        .run(context -> {
          assertThat(context).hasNotFailed();
          assertThat(context).doesNotHaveBean(MessagePublisher.class);
        });
  }

  @Test
  void startsWithoutSnapshotsWhenTheStartupCheckIsOff() {
    contextRunner()
        .withPropertyValues("ccd.messaging.require-snapshots-on-startup=false")
        .run(context -> {
          assertThat(context).hasNotFailed();
          assertThat(context).hasSingleBean(MessagePublisher.class);
        });
  }

  @Test
  void failsTheEventWhenItsCaseTypeHasNoSnapshot() {
    contextRunner()
        .withPropertyValues("ccd.messaging.require-snapshots-on-startup=false")
        .run(context -> assertThatThrownBy(() -> context.getBean(MessagePublisher.class).publishEvent(
                1L,
                "user",
                "event",
                "Submitted",
                CaseDetails.builder().caseTypeId("ET_EnglandWales").build(),
                1L,
                LocalDateTime.now()))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("CCD messaging is enabled but there is no definition snapshot for case type ET_EnglandWales"));
  }

  // The SDK's test tasks turn the startup check off, as the plugin does for consumers' tests.
  private ApplicationContextRunner startupCheckOn() {
    return contextRunner().withPropertyValues("ccd.messaging.require-snapshots-on-startup=true");
  }

  private ApplicationContextRunner contextRunner() {
    var mapper = new DefinitionMapperConfiguration().definitionMapper();
    var registry = new DefinitionRegistry(mapper, snapshotDirectory.toFile());

    return new ApplicationContextRunner()
        .withUserConfiguration(MessagingPropertiesAutoConfiguration.class, MessagePublisher.class)
        .withBean(DefinitionRegistry.class, () -> registry)
        .withBean("ccd_mapper", ObjectMapper.class, () -> mapper)
        .withBean(NamedParameterJdbcTemplate.class,
            () -> new NamedParameterJdbcTemplate(new DriverManagerDataSource()));
  }
}
