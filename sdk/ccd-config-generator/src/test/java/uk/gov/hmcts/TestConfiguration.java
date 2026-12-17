package uk.gov.hmcts;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import uk.gov.hmcts.ccd.sdk.tasklist.InMemoryDraftStore;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListDraftStore;

// For bootstrapping the spring context in integration tests.
@SpringBootApplication
public class TestConfiguration {

  @Bean
  public TaskListDraftStore taskListDraftStore() {
    return new InMemoryDraftStore();
  }
}
