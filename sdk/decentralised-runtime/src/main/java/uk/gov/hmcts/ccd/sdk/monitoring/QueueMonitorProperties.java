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

  /** How often a summary of every queue is logged. An overdue queue is also logged at every check. */
  private Duration heartbeat = Duration.ofMinutes(5);

  /** Settings for each queue, by name. */
  private Map<String, Queue> queues = new HashMap<>();

  boolean enabled(QueueProbe probe) {
    Queue queue = queues.get(probe.queue());
    return queue == null || queue.isEnabled();
  }

  Duration overdueAfter(QueueProbe probe) {
    Queue queue = queues.get(probe.queue());
    return queue == null || queue.getOverdueAfter() == null ? probe.defaultOverdueAfter() : queue.getOverdueAfter();
  }

  @Getter
  @Setter
  static class Queue {

    /** False to stop checking the queue, such as where its work is deliberately turned off. */
    private boolean enabled = true;

    /** How long an item may be due before the queue is reported as overdue. */
    private Duration overdueAfter;
  }
}
