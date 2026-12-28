package uk.gov.hmcts.ccd.sdk.tasklist;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import uk.gov.hmcts.ccd.sdk.api.CCD;
import uk.gov.hmcts.ccd.sdk.api.HasLabel;
import uk.gov.hmcts.ccd.sdk.type.AddressUK;
import uk.gov.hmcts.ccd.sdk.type.DynamicList;
import uk.gov.hmcts.ccd.sdk.type.FieldType;
import uk.gov.hmcts.ccd.sdk.type.ListValue;
import uk.gov.hmcts.ccd.sdk.type.YesOrNo;

/** A case with one answer of each type the summary writes. */
@Data
public class SummaryCase {

  private String text;
  private YesOrNo yesOrNo;
  private Frequency frequency;
  private Reason reason;
  private List<Reason> reasons;
  private LocalDate date;
  @CCD(typeOverride = FieldType.MoneyGBP)
  private String rent;
  private AddressUK address;
  private DynamicList chosen;
  private List<ListValue<Doc>> documents;
  private List<ListValue<AddressUK>> addresses;
  @CCD(typeOverride = FieldType.MoneyGBP)
  private List<String> rents;
  private List<ListValue<Details>> detailsList;
  private Details details;
  private Details secondDetails;
  @CCD(label = "Enter address details")
  private AddressUK serviceAddress;
  private Set<Ground> grounds;

  public enum Frequency {
    FORTNIGHTLY
  }

  public enum Ground {
    @CCD(label = "Serious rent arrears (ground 8)")
    SERIOUS_GROUND8,
    @CCD(label = "Rent arrears (ground 10)")
    RENT_GROUND10,
    @CCD(hint = "Persistent delay in paying rent (ground 11)")
    PERSISTENT_GROUND11
  }

  public enum Reason implements HasLabel {
    DEMOTION("Demotion of tenancy"), SUSPENSION("Suspension of right to buy");

    private final String label;

    Reason(String label) {
      this.label = label;
    }

    @Override
    public String getLabel() {
      return label;
    }
  }

  @Data
  public static class Doc {
    private String documentFilename;
  }

  @Data
  public static class Details {
    private YesOrNo hasReasons;
    private String reasons;
    @CCD(label = "Declared label")
    private String declared;
    @JsonProperty("PostCode")
    private String postCode;
    @JsonProperty("Name")
    private String name;
    @CCD(label = "Correspondence address")
    private AddressUK correspondenceAddress;
  }
}
