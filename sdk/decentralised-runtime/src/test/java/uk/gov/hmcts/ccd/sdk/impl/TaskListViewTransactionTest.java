package uk.gov.hmcts.ccd.sdk.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListDraftChanges;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListDraftStore;

/**
 * The case view runs under Spring's own transaction handling with a transaction manager as a service configures it
 * by default, so one that does not allow nested transactions. The connection is a stand-in; the transaction
 * handling is real.
 */
class TaskListViewTransactionTest {

  interface FailingDrafts extends TaskListDraftStore {
    void failWith(boolean failing);
  }

  @Transactional
  static class Drafts implements FailingDrafts {
    private volatile boolean failing;

    @Override
    public void failWith(boolean failing) {
      this.failing = failing;
    }

    @Override
    public Optional<String> load(long caseReference, String eventId) {
      if (failing) {
        TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
        throw new IllegalStateException("the draft table is unavailable");
      }
      return Optional.empty();
    }

    @Override
    public void patch(long caseReference, String eventId, TaskListDraftChanges changes) {
    }

    @Override
    public void reset(long caseReference, String eventId) {
    }
  }

  @EnableTransactionManagement
  static class Configuration {
  }

  private AnnotationConfigApplicationContext context() throws Exception {
    var connection = mock(Connection.class);
    var dataSource = mock(DataSource.class);
    when(dataSource.getConnection()).thenReturn(connection);
    var drafts = new Drafts();
    var context = new AnnotationConfigApplicationContext();
    context.register(Configuration.class);
    context.registerBean("drafts", FailingDrafts.class, () -> drafts);
    context.registerBean(PlatformTransactionManager.class, () -> new DataSourceTransactionManager(dataSource));
    context.registerBean(CaseProjectionService.class,
        () -> CaseProjectionTaskListTest.service(mock(CaseDataRepository.class), drafts));
    context.refresh();
    return context;
  }

  @Test
  void theTaskListFieldsAppearAndAFailingDraftStoreLeavesTheCaseViewWorking() throws Exception {
    try (var context = context()) {
      var service = context.getBean(CaseProjectionService.class);
      var drafts = context.getBean(FailingDrafts.class);

      var withFields = service.withTaskListFields(service.load(List.of(1L)));
      assertThat(withFields.get(0).getCaseDetails().getData()).containsKey("aboutYouStatus");

      drafts.failWith(true);
      var cases = service.load(List.of(1L));
      var withoutFields = service.withTaskListFields(cases);

      assertThat(withoutFields).hasSize(1);
      assertThat(withoutFields.get(0).getCaseDetails().getData()).doesNotContainKey("aboutYouStatus");
      assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
    }
  }
}
