package uk.gov.hmcts.ccd.sdk.monitoring;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "ccd.sdk.queue-monitor")
class QueueMonitorProperties {

  private Duration interval = Duration.ofMinutes(1);

  /** How often a queue's state is logged while it is fine. An overdue queue is logged at every check. */
  private Duration heartbeat = Duration.ofMinutes(5);

  /** By queue name: how long an item may be due before its queue is reported as overdue. */
  private Map<String, Duration> overdueAfter = new HashMap<>();

  Duration overdueAfter(QueueProbe probe) {
    return overdueAfter.getOrDefault(probe.queue(), probe.defaultOverdueAfter());
  }
}
