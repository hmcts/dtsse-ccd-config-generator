package uk.gov.hmcts.reform;

import lombok.Data;
import uk.gov.hmcts.ccd.sdk.api.CCD;

@Data
public class TaskListGoldenCaseData {

  @CCD(label = "Country")
  private String country;

  @CCD(label = "Claims rent")
  private String claimsRent;

  @CCD(label = "Your name")
  private String yourName;

  @CCD(label = "Rent due")
  private String rentDue;

  @CCD(label = "Statement of truth")
  private String statementOfTruth;
}
