package uk.gov.hmcts.reform;

import lombok.Data;
import uk.gov.hmcts.ccd.sdk.api.CCD;

@Data
public class TaskListExtrasGoldenCaseData {

  @CCD(label = "Country")
  private String country;

  @CCD(label = "Statement of truth")
  private String statementOfTruth;
}
