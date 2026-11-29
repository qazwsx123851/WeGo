package com.wego.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The server writes amounts the way the amount field does (lib/amount.js): the same sign
 * and the same number of decimals for a currency.
 */
@DisplayName("MoneyFormat")
class MoneyFormatTest {

    @Test
    @DisplayName("yen, won and Taiwan dollars are written without decimals")
    void format_wholeUnitCurrencies_noDecimals() {
        assertThat(MoneyFormat.format(new BigDecimal("4500"), "JPY")).isEqualTo("¥4,500");
        assertThat(MoneyFormat.format(new BigDecimal("12000.00"), "KRW")).isEqualTo("₩12,000");
        assertThat(MoneyFormat.format(new BigDecimal("1200.4"), "TWD")).isEqualTo("NT$1,200");
        assertThat(MoneyFormat.fractionDigits("TWD")).isZero();
    }

    @Test
    @DisplayName("dollars and euros keep two decimals")
    void format_decimalCurrencies_twoDecimals() {
        assertThat(MoneyFormat.format(new BigDecimal("12.5"), "USD")).isEqualTo("$12.50");
        assertThat(MoneyFormat.format(new BigDecimal("1234567.891"), "EUR")).isEqualTo("€1,234,567.89");
        assertThat(MoneyFormat.fractionDigits("USD")).isEqualTo(2);
    }

    @Test
    @DisplayName("rounds half up to the currency's decimals")
    void format_roundsHalfUp() {
        assertThat(MoneyFormat.format(new BigDecimal("0.5"), "JPY")).isEqualTo("¥1");
        assertThat(MoneyFormat.format(new BigDecimal("2.005"), "USD")).isEqualTo("$2.01");
    }

    @Test
    @DisplayName("a negative amount starts with the minus sign, zero has none")
    void format_negativeAndZero() {
        assertThat(MoneyFormat.format(new BigDecimal("-300"), "JPY")).isEqualTo("-¥300");
        assertThat(MoneyFormat.format(new BigDecimal("-0.2"), "JPY")).isEqualTo("¥0");
        assertThat(MoneyFormat.format(null, "TWD")).isEqualTo("NT$0");
    }

    @Test
    @DisplayName("a currency without a short sign shows its code; lower case is accepted")
    void symbol_fallsBackToTheCode() {
        assertThat(MoneyFormat.symbol("CHF")).isEqualTo("CHF");
        assertThat(MoneyFormat.format(new BigDecimal("8"), "CHF")).isEqualTo("CHF8.00");
        assertThat(MoneyFormat.format(new BigDecimal("8"), "jpy")).isEqualTo("¥8");
    }

    @Test
    @DisplayName("something that is not a currency code is written with two decimals and never throws")
    void format_unknownCode() {
        assertThat(MoneyFormat.fractionDigits("???")).isEqualTo(2);
        assertThat(MoneyFormat.fractionDigits(null)).isEqualTo(2);
        assertThat(MoneyFormat.format(new BigDecimal("5"), null)).isEqualTo("5.00");
    }
}
