package uk.gov.hmcts.ccd.sdk.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.junit4.SpringRunner;
import uk.gov.hmcts.reform.TaskListGoldenCaseData;
import uk.gov.hmcts.reform.ccd.client.model.CaseDetails;

@RunWith(SpringRunner.class)
@SpringBootTest
public class CcdCallbackExecutorTest {

  @Autowired
  private CcdCallbackExecutor executor;

  @Test
  public void theFieldsATaskListGeneratesAreLeftOutOfTheCaseDataACallbackReads() {
    Map<String, Object> data = new HashMap<>();
    data.put("country", "England");
    data.put("aboutYouStatus", "AVAILABLE");
    data.put("aboutYouEntryPage", "aboutPage");
    data.put("makeClaimTaskListShown", "Yes");
    var details = CaseDetails.builder().caseTypeId("TaskListGolden").data(data).build();

    var converted = executor.convertCaseDetails(details);

    assertThat(((TaskListGoldenCaseData) converted.getData()).getCountry()).isEqualTo("England");
  }
}
