package uk.gov.hmcts.ccd.sdk.servicebus;

import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import uk.gov.hmcts.ccd.sdk.monitoring.QueueProbe;
import uk.gov.hmcts.ccd.sdk.monitoring.QueueStatus;

/**
 * Case events waiting to be published, on instances that run {@link CcdCaseEventScheduler}.
 */
@ConditionalOnClass(name = "uk.gov.hmcts.ccd.sdk.monitoring.QueueProbe")
@ConditionalOnProperty(
    name = {"spring.jms.servicebus.enabled", "ccd.servicebus.scheduler-enabled"},
    havingValue = "true"
)
@Component
class ServiceBusQueueProbe implements QueueProbe {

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
