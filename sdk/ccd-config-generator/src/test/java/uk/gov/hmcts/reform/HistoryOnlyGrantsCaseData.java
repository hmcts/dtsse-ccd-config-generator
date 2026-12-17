package uk.gov.hmcts.reform;

import java.util.List;
import lombok.Data;
import uk.gov.hmcts.ccd.sdk.api.CCD;
import uk.gov.hmcts.ccd.sdk.type.ListValue;

@Data
public class HistoryOnlyGrantsCaseData {

  @CCD(label = "A field")
  private String aField;

  @CCD(label = "Notes")
  private List<ListValue<String>> notes;
}
