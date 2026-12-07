package uk.gov.hmcts.ccd.sdk.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Pure helpers on {@link CcdEventTestSupport} that do not need Spring. */
class CcdEventTestSupportUnitTest {

  private final ObjectMapper mapper = new ObjectMapper();

  @Test
  void rowChangeOnlyRequiresExactlyOneChange() throws Exception {
    var row = new CcdEventTestSupport.RowChange(
        "public", "cases", CcdEventTestSupport.RowChange.Operation.INSERT, null,
        mapper.readTree("{\"value\":1}"));

    assertThat(CcdEventTestSupport.RowChange.only(List.of(row), "cases")).isSameAs(row);
    assertThat(row.newValues(ValueRow.class).value()).isEqualTo(1);

    assertThatThrownBy(() -> CcdEventTestSupport.RowChange.only(List.of(), "cases"))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("Expected one change");
    assertThatThrownBy(() -> CcdEventTestSupport.RowChange.only(List.of(row, row), "cases"))
        .isInstanceOf(AssertionError.class);
  }

  @Test
  void unexpectedResponseExposesStatusAndBody() {
    var response = new CcdEventTestSupport.UnexpectedResponse("POST", "/cases", 503, "down");
    assertThat(response.status()).isEqualTo(503);
    assertThat(response.body()).isEqualTo("down");
    assertThat(response.getMessage()).contains("POST", "/cases", "503", "down");
  }

  public record ValueRow(int value) {
  }
}
