package uk.gov.hmcts.ccd.sdk.bankholidays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

class BankHolidaysRefresherTest {

  @Test
  void savesFetchedHolidaysThenReloads() throws Exception {
    GovUkBankHolidays govUk = mock(GovUkBankHolidays.class);
    BankHolidayStore store = mock(BankHolidayStore.class);
    BankHolidays bankHolidays = mock(BankHolidays.class);
    List<BankHoliday> fetched = GovUkBankHolidays.seed();
    when(govUk.fetch()).thenReturn(fetched);

    new BankHolidaysRefresher(govUk, store, bankHolidays).refresh();

    verify(store).save(fetched);
    verify(bankHolidays).reload();
  }

  @Test
  void keepsStoredHolidaysWhenFetchFails() throws Exception {
    GovUkBankHolidays govUk = mock(GovUkBankHolidays.class);
    BankHolidayStore store = mock(BankHolidayStore.class);
    BankHolidays bankHolidays = mock(BankHolidays.class);
    when(govUk.fetch()).thenThrow(new IOException("offline"));

    new BankHolidaysRefresher(govUk, store, bankHolidays).refresh();

    verify(store, never()).save(org.mockito.ArgumentMatchers.any());
    verify(bankHolidays).reload();
  }

  @Test
  void restoresInterruptStatusWhenFetchIsInterrupted() throws Exception {
    GovUkBankHolidays govUk = mock(GovUkBankHolidays.class);
    BankHolidayStore store = mock(BankHolidayStore.class);
    BankHolidays bankHolidays = mock(BankHolidays.class);
    org.mockito.Mockito.doAnswer(invocation -> {
      throw new InterruptedException();
    }).when(govUk).fetch();
    Thread.interrupted();

    new BankHolidaysRefresher(govUk, store, bankHolidays).refresh();

    assertThat(Thread.interrupted()).isTrue();
    verify(store, never()).save(org.mockito.ArgumentMatchers.any());
    verify(bankHolidays, never()).reload();
  }
}