package uk.gov.hmcts.ccd.sdk.taskmanagement.delay.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import uk.gov.hmcts.ccd.sdk.taskmanagement.delay.DelayUntilRequest;

class DelayUntilCalculatorTest {

  private final DelayUntilCalculator calculator = new DelayUntilCalculator() {
    @Override
    public boolean supports(DelayUntilRequest delayUntilRequest) {
      return false;
    }

    @Override
    public LocalDateTime calculateDate(DelayUntilRequest delayUntilRequest) {
      return null;
    }
  };

  @Test
  void parseDateTimeHandlesIsoZonedDateTime() {
    ZonedDateTime zoned = ZonedDateTime.of(2024, 3, 15, 9, 30, 0, 0, ZoneId.of("Europe/London"));
    String input = zoned.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);

    LocalDateTime parsed = calculator.parseDateTime(input);

    assertThat(parsed).isEqualTo(zoned.withZoneSameLocal(ZoneId.systemDefault()).toLocalDateTime());
  }

  @Test
  void parseDateTimeHandlesDateOnlyValues() {
    LocalDateTime parsed = calculator.parseDateTime("2024-06-01");

    assertThat(parsed).isEqualTo(LocalDateTime.of(2024, 6, 1, 0, 0));
  }

  @Test
  void parseDateTimeHandlesIsoDateTimeWithT() {
    LocalDateTime parsed = calculator.parseDateTime("2024-06-01T14:45:30");

    assertThat(parsed).isEqualTo(LocalDateTime.of(2024, 6, 1, 14, 45, 30));
  }

  @Test
  void parseDateTimeRejectsInvalidTimeContainingT() {
    assertThatThrownBy(() -> calculator.parseDateTime("2024-06-01Tnot-a-time"))
        .isInstanceOf(RuntimeException.class)
        .hasMessageContaining("Provided date has invalid format");
  }

  @Test
  void parseDateTimeWithFormatterReturnsEmptyWhenUnparseable() {
    Optional<LocalDateTime> parsed = calculator.parseDateTime(
        "2024-06-01T14:45", DateTimeFormatter.ISO_ZONED_DATE_TIME);

    assertThat(parsed).isEmpty();
  }

  @Test
  void parseDateTimeWithFormatterParsesValidValue() {
    Optional<LocalDateTime> parsed = calculator.parseDateTime(
        "2024-06-01T14:45:30", DateTimeFormatter.ISO_DATE_TIME);

    assertThat(parsed).contains(LocalDateTime.of(2024, 6, 1, 14, 45, 30));
  }
}