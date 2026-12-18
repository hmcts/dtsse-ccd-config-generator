package uk.gov.hmcts.ccd.sdk.servicebus;

import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@ConfigurationProperties(prefix = "ccd.servicebus")
public class CcdServiceBusProperties {

  @Setter
  private boolean schedulerEnabled = false;

  private final String messageType = "CASE_EVENT";

  @Setter
  private int batchSize = 100;

  @Setter
  private int publishedRetentionDays = 90;

  // How long to wait for a notification before publishing anyway, and how long to back off while the broker fails.
  @Setter
  private Duration pollInterval = Duration.ofSeconds(10);

  // LISTEN for commits; turn off behind a connection pooler in transaction mode, which does not support it.
  @Setter
  private boolean listenEnabled = true;

  @Setter
  private String destination;
}
