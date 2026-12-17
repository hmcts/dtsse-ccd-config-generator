package uk.gov.hmcts.ccd.sdk.bankholidays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.time.LocalDate;
import java.time.Year;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class BundledBankHolidaysTest {

  /**
   * Services' tests use {@link BankHolidays#bundled()} with today's date, and a year the seed lacks
   * throws. Failing a year early leaves time to refresh bank-holidays-seed.json from GOV.UK before
   * those tests break.
   */
  @ParameterizedTest
  @EnumSource(Division.class)
  void seedCoversNextYear(Division division) {
    int nextYear = Year.now().getValue() + 1;

    assertThat(BankHolidays.bundled().holidays(division))
        .as("bank-holidays-seed.json for %s; refresh it from https://www.gov.uk/bank-holidays.json", division)
        .anyMatch(holiday -> holiday.date().getYear() == nextYear);
    assertThatCode(() -> BankHolidays.bundled().isBankHoliday(division, LocalDate.of(nextYear, 6, 1)))
        .doesNotThrowAnyException();
  }
}
