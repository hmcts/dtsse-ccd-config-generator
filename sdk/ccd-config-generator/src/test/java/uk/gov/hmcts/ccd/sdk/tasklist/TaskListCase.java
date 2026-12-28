package uk.gov.hmcts.ccd.sdk.tasklist;

import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import uk.gov.hmcts.ccd.sdk.api.CCD;
import uk.gov.hmcts.ccd.sdk.type.YesOrNo;

/** A small case with a nested complex, as task list tests need. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaskListCase {

  @CCD(label = "Country")
  private String country;

  @CCD(label = "Claims rent")
  private String claimsRent;

  @CCD(label = "Your name")
  private String yourName;

  @CCD(label = "Your email")
  private String yourEmail;

  @CCD(label = "Defendant")
  private Person defendant;

  @CCD(label = "Notes")
  private String notes;

  @CCD(label = "Rent due")
  private String rentDue;

  @CCD(label = "Is the rent paid?")
  private YesOrNo rentPaid;

  @CCD(label = "Statement of truth")
  private String statementOfTruth;

  @CCD(label = "Tags")
  @Builder.Default
  private List<String> tags = new ArrayList<>();

  @CCD(label = "Derived flag")
  private String derivedFlag;

  @Data
  @Builder
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Person {
    private String firstName;
    private String derivedName;
    private Contact contact;
  }

  @Data
  @Builder
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Contact {
    private String phone;
    private String derivedPhone;
  }
}
