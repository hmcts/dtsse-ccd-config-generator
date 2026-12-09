package uk.gov.hmcts.ccd.sdk.monitoring;

import java.time.Duration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Case events waiting to be published. {@code ccd-servicebus-support} registers it on instances that run its
 * scheduler.
 */
public class ServiceBusQueueProbe implements QueueProbe {

  // time_stamp is the case event's created_date, which is UTC.
  private static final String SQL = """
      select count(*) as waiting,
             extract(epoch from (now() at time zone 'UTC') - min(time_stamp)) as oldest_due_seconds,
             0 as failed
        from ccd.message_queue_candidates
       where published is null
      """;

  @Override
  public String queue() {
    return "service-bus";
  }

  @Override
  public Duration defaultOverdueAfter() {
    return Duration.ofMinutes(5);
  }

  @Override
  public QueueStatus measure(JdbcTemplate jdbc) {
    return QueueStatus.query(jdbc, SQL);
  }
}
