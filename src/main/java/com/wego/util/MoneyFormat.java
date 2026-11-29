package com.wego.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Currency;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Amounts of money as the pages show them: 「¥4,500」「NT$1,200」「$12.50」.
 *
 * The same rules as the browser side (src/main/frontend/src/js/lib/amount.js), so an amount
 * reads the same whether the server or the amount field wrote it: the currency's sign in
 * front, thousands grouped, and as many decimals as the currency is written with.
 *
 * @contract
 *   - calledBy: view helpers
 */
public final class MoneyFormat {

    /** Currencies written without decimals although ISO 4217 gives them two. */
    private static final Set<String> WHOLE_UNITS = Set.of("TWD");

    private static final Map<String, String> SYMBOLS = Map.of(
            "TWD", "NT$", "JPY", "¥", "USD", "$", "EUR", "€", "KRW", "₩",
            "GBP", "£", "CNY", "CN¥", "HKD", "HK$", "THB", "฿");

    private static final int UNKNOWN_CURRENCY_DIGITS = 2;

    private MoneyFormat() {}

    /**
     * How many decimal places amounts in a currency are written with.
     *
     * @contract
     *   - post: 0 for JPY, KRW, TWD; 2 for USD, EUR; 2 for a code that is not a currency
     *
     * @param currency ISO 4217 code, may be null
     * @return the number of decimals
     */
    public static int fractionDigits(String currency) {
        String code = normalize(currency);
        if (WHOLE_UNITS.contains(code)) {
            return 0;
        }
        try {
            int digits = Currency.getInstance(code).getDefaultFractionDigits();
            return digits >= 0 ? digits : UNKNOWN_CURRENCY_DIGITS;
        } catch (IllegalArgumentException e) {
            return UNKNOWN_CURRENCY_DIGITS;
        }
    }

    /**
     * The sign in front of an amount.
     *
     * @contract
     *   - post: the short sign of the currency (NT$, ¥, $ …), or the code itself for a
     *           currency without one
     *
     * @param currency ISO 4217 code, may be null
     * @return the sign
     */
    public static String symbol(String currency) {
        String code = normalize(currency);
        return SYMBOLS.getOrDefault(code, code);
    }

    /**
     * Writes an amount for people to read.
     *
     * @contract
     *   - post: sign, grouped thousands, the currency's decimals, rounded half up
     *   - post: a negative amount starts with a minus sign: 「-¥300」
     *   - post: null counts as zero
     *
     * @param amount the amount, may be null
     * @param currency ISO 4217 code, may be null
     * @return the amount as text
     */
    public static String format(BigDecimal amount, String currency) {
        int digits = fractionDigits(currency);
        BigDecimal rounded = (amount != null ? amount : BigDecimal.ZERO).setScale(digits, RoundingMode.HALF_UP);

        DecimalFormat pattern = new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.ROOT));
        pattern.setMinimumFractionDigits(digits);
        pattern.setMaximumFractionDigits(digits);

        String number = pattern.format(rounded.abs());
        return (rounded.signum() < 0 ? "-" : "") + symbol(currency) + number;
    }

    private static String normalize(String currency) {
        return currency == null ? "" : currency.trim().toUpperCase(Locale.ROOT);
    }
}
