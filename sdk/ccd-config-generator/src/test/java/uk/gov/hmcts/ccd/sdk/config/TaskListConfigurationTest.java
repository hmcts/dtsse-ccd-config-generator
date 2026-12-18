package uk.gov.hmcts.ccd.sdk.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.runtime.TaskListRuntime;
import uk.gov.hmcts.ccd.sdk.tasklist.InMemoryDraftStore;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListDraftStore;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListFixtures;

public class TaskListConfigurationTest {

  private ApplicationContextRunner runner() {
    var builder = TaskListFixtures.newBuilder();
    TaskListFixtures.threeSections(builder);
    var registry = new ResolvedConfigRegistry(List.of(builder.build()));
    return new ApplicationContextRunner()
        .withUserConfiguration(TaskListConfiguration.class)
        .withBean(ObjectMapper.class, ObjectMapper::new)
        .withBean(ResolvedConfigRegistry.class, () -> registry);
  }

  @Test
  public void startupFailsWhenATaskListEventHasNoDraftStore() {
    runner().withBean(TaskListRuntime.class).run(context ->
        assertThat(context).hasFailed().getFailure().hasStackTraceContaining("TaskListDraftStore"));
  }

  @Test
  public void startupFailsWhenATaskListEventHasNoRuntime() {
    runner().withBean(TaskListDraftStore.class, InMemoryDraftStore::new).run(context ->
        assertThat(context).hasFailed().getFailure().hasStackTraceContaining("TaskListRuntime"));
  }

  @Test
  public void startupSucceedsWithTheDraftStoreAndTheRuntime() {
    runner().withBean(TaskListDraftStore.class, InMemoryDraftStore::new).withBean(TaskListRuntime.class)
        .run(context -> assertThat(context).hasNotFailed());
  }
}
