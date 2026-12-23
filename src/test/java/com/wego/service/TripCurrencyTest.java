package com.wego.service;

import com.wego.entity.Expense;
import com.wego.entity.ExpenseSplit;
import com.wego.entity.Payment;
import com.wego.service.external.ExchangeRateException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("TripCurrency: an amount in the trip's currency")
class TripCurrencyTest {

    @Mock
    private ExchangeRateService rates;

    private static BigDecimal amount(String value) {
        return new BigDecimal(value);
    }

    private static Expense expense(String value, String currency, String rate) {
        Expense expense = new Expense();
        expense.setAmount(amount(value));
        expense.setCurrency(currency);
        expense.setExchangeRate(rate == null ? null : amount(rate));
        return expense;
    }

    @Test
    @DisplayName("already in the trip's currency, or with no currency recorded - the amount itself, and no rate is asked for")
    void sameCurrency() {
        TripCurrency twd = TripCurrency.of("TWD", rates);

        assertThat(twd.of(amount("120.5"), "TWD", null)).isEqualTo(amount("120.5"));
        assertThat(twd.of(amount("120.5"), null, amount("0.2"))).isEqualTo(amount("120.5"));
        assertThat(twd.allConverted()).isTrue();
        verifyNoInteractions(rates);
    }

    @Test
    @DisplayName("a rate fixed on the record wins over today's: amount x rate, to 2 places")
    void fixedRate() {
        TripCurrency twd = TripCurrency.of("TWD", rates);

        assertThat(twd.of(amount("1000"), "JPY", amount("0.2049"))).isEqualTo(amount("204.90"));
        assertThat(twd.of(amount("3"), "USD", amount("31.335"))).isEqualTo(amount("94.01"));
        verifyNoInteractions(rates);
    }

    @Test
    @DisplayName("no rate fixed (or one that is not above zero) - today's rate")
    void todaysRate() {
        when(rates.convert(amount("1000"), "JPY", "TWD")).thenReturn(amount("210.00"));
        TripCurrency twd = TripCurrency.of("TWD", rates);

        assertThat(twd.of(amount("1000"), "JPY", null)).isEqualTo(amount("210.00"));
        assertThat(twd.of(amount("1000"), "JPY", BigDecimal.ZERO)).isEqualTo(amount("210.00"));
        assertThat(twd.allConverted()).isTrue();
    }

    @Test
    @DisplayName("today's rate cannot be had - the amount unconverted, and the pair is named once however many amounts it touched")
    void rateNotToBeHad() {
        when(rates.convert(any(), any(), any())).thenThrow(ExchangeRateException.apiError("down"));
        TripCurrency twd = TripCurrency.of("TWD", rates);

        assertThat(twd.of(amount("1000"), "JPY", null)).isEqualTo(amount("1000"));
        assertThat(twd.of(amount("50"), "JPY", null)).isEqualTo(amount("50"));
        assertThat(twd.of(amount("5"), "USD", null)).isEqualTo(amount("5"));

        assertThat(twd.allConverted()).isFalse();
        assertThat(twd.warnings()).containsExactly("JPY → TWD 匯率取得失敗，使用原始金額", "USD → TWD 匯率取得失敗，使用原始金額");
    }

    @Test
    @DisplayName("no rate service at all - the same, said differently")
    void noRateService() {
        TripCurrency twd = TripCurrency.of("TWD", null);

        assertThat(twd.of(amount("1000"), "JPY", null)).isEqualTo(amount("1000"));
        assertThat(twd.warnings()).containsExactly("JPY → TWD 匯率服務不可用，使用原始金額");
        // a fixed rate needs no service
        assertThat(twd.of(amount("1000"), "JPY", amount("0.2"))).isEqualTo(amount("200.00"));
    }

    @Test
    @DisplayName("an expense and a share of it use the expense's currency and rate; a payment has no fixed rate")
    void records() {
        when(rates.convert(amount("30"), "USD", "TWD")).thenReturn(amount("940.00"));
        TripCurrency twd = TripCurrency.of("TWD", rates);
        Expense dinner = expense("9000", "JPY", "0.2");
        ExpenseSplit share = new ExpenseSplit();
        share.setAmount(amount("3000"));
        Payment payment = Payment.builder().amount(amount("30")).currency("USD").build();

        assertThat(twd.of(dinner)).isEqualTo(amount("1800.00"));
        assertThat(twd.of(share, dinner)).isEqualTo(amount("600.00"));
        assertThat(twd.of(payment)).isEqualTo(amount("940.00"));
        assertThat(twd.code()).isEqualTo("TWD");
    }
}
