package uk.gov.hmcts.ccd.sdk.doctoolkit.jobs;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import uk.gov.hmcts.ccd.sdk.doctoolkit.support.OutboxDatabase;
import uk.gov.hmcts.ccd.sdk.monitoring.QueueStatus;

class DocJobQueueProbeTest {

  private static final long REFERENCE = 1000000000000099L;

  private final JdbcTemplate jdbc = new JdbcTemplate(OutboxDatabase.dataSource());
  private final DocJobQueueProbe probe = new DocJobQueueProbe();

  @BeforeEach
  void setUp() {
    jdbc.update("delete from bundling.doc_job");
    jdbc.update("""
        insert into ccd.case_data
          (id, reference, case_revision, security_classification, jurisdiction, case_type_id, state, data)
        values (?, ?, 1, 'PUBLIC', 'DIVORCE', 'E2E', 'Submitted', '{}'::jsonb)
        on conflict (reference) do nothing
        """, REFERENCE, REFERENCE);
  }

  @Test
  void reportsDocumentsWaitingToBeRendered() {
    insertJob("bundle", "2 hours");
    insertJob("letter", "5 minutes");

    QueueStatus status = probe.measure(jdbc);

    assertThat(status.waiting()).isEqualTo(2);
    assertThat(status.oldestDue()).isBetween(Duration.ofHours(2), Duration.ofHours(2).plusMinutes(1));
    assertThat(status.failed()).isZero();
  }

  @Test
  void backgroundWorkCountsAsWaitingButNotAsOverdue() {
    insertJob("rebuild", "5 hours", 1);
    insertJob("letter", "5 minutes");

    QueueStatus status = probe.measure(jdbc);

    assertThat(status.waiting()).isEqualTo(2);
    assertThat(status.oldestDue()).isBetween(Duration.ofMinutes(5), Duration.ofMinutes(6));
  }

  @Test
  void reportsNothingDueWhenEmpty() {
    assertThat(probe.measure(jdbc)).isEqualTo(new QueueStatus(0, Duration.ZERO, 0));
  }

  private void insertJob(String key, String ago) {
    insertJob(key, ago, 0);
  }

  private void insertJob(String key, String ago, int priority) {
    jdbc.update("""
        insert into bundling.doc_job
          (case_reference, job_key, case_revision, fingerprint, request, submitted_at, priority)
        values (?, ?, 1, gen_random_uuid(), '{}', now() - ?::interval, ?)
        """, REFERENCE, key, ago, priority);
  }
}
