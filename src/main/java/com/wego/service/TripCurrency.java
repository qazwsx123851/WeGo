package com.wego.service;

import com.wego.domain.statistics.Amounts;
import com.wego.entity.Expense;
import com.wego.entity.ExpenseSplit;
import com.wego.entity.Payment;
import lombok.extern.slf4j.Slf4j;
import org.springframework.lang.Nullable;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Amounts brought into a trip's currency, for one piece of work (one answer).
 *
 * The one rule, in order:
 * <ol>
 *   <li>an amount already in the trip's currency is itself;</li>
 *   <li>a record with a rate fixed on it is converted at that rate — what people owe each
 *       other must not move with the market after the trip;</li>
 *   <li>otherwise at today's rate;</li>
 *   <li>and when today's rate cannot be had, the amount is counted unconverted and the
 *       pair of currencies is remembered: the figure is then wrong by the rate, and
 *       whoever made it can say so ({@link #warnings()}) and must not keep it
 *       ({@link #allConverted()}).</li>
 * </ol>
 *
 * Make one for each answer; it is not shared between threads.
 */
@Slf4j
public final class TripCurrency implements Amounts {

    private static final int SCALE = 2;

    private final String code;
    @Nullable
    private final ExchangeRateService rates;
    private final Set<String> warnings = new LinkedHashSet<>();

    private TripCurrency(String code, @Nullable ExchangeRateService rates) {
        this.code = code;
        this.rates = rates;
    }

    /**
     * @contract
     *   - pre: code is the trip's base currency
     *   - pre: rates may be null (no rate service): nothing can then be converted at
     *          today's rate, which is recorded like any other failure
     */
    public static TripCurrency of(String code, @Nullable ExchangeRateService rates) {
        return new TripCurrency(code, rates);
    }

    /** The trip's currency. */
    public String code() {
        return code;
    }

    @Override
    public BigDecimal of(Expense expense) {
        return of(expense.getAmount(), expense.getCurrency(), expense.getExchangeRate());
    }

    @Override
    public BigDecimal of(ExpenseSplit share, Expense expense) {
        return of(share.getAmount(), expense.getCurrency(), expense.getExchangeRate());
    }

    @Override
    public BigDecimal of(Payment payment) {
        return of(payment.getAmount(), payment.getCurrency(), null);
    }

    /**
     * An amount of a record, in the trip's currency.
     *
     * @contract
     *   - pre: amount != null
     *   - pre: currency is the record's (null counts as the trip's); fixedRate is the rate
     *          kept on the record, or null
     *   - post: the amount itself when it is already in the trip's currency; else at the
     *           fixed rate when there is one above zero; else at today's rate — both to 2
     *           decimal places
     *   - post: when today's rate cannot be had: the amount itself, and warnings() names
     *           the pair of currencies
     *   - post: never throws for a rate that cannot be had
     */
    public BigDecimal of(BigDecimal amount, @Nullable String currency, @Nullable BigDecimal fixedRate) {
        if (currency == null || currency.equals(code)) {
            return amount;
        }
        if (fixedRate != null && fixedRate.signum() > 0) {
            return amount.multiply(fixedRate).setScale(SCALE, RoundingMode.HALF_UP);
        }
        return atTodaysRate(amount, currency);
    }

    private BigDecimal atTodaysRate(BigDecimal amount, String currency) {
        if (rates == null) {
            log.warn("No rate service: {} is counted as {} unconverted", currency, code);
            warnings.add(String.format("%s → %s 匯率服務不可用，使用原始金額", currency, code));
            return amount;
        }
        try {
            return rates.convert(amount, currency, code);
        } catch (RuntimeException e) {
            log.error("Failed to convert {} {} to {}: {}", amount, currency, code, e.getMessage());
            warnings.add(String.format("%s → %s 匯率取得失敗，使用原始金額", currency, code));
            return amount;
        }
    }

    /**
     * @contract
     *   - post: one sentence, for the person reading the figure, for each pair of
     *           currencies that could not be converted; empty when everything was
     */
    public List<String> warnings() {
        return List.copyOf(warnings);
    }

    /** Whether every amount asked for so far is truly in the trip's currency. */
    public boolean allConverted() {
        return warnings.isEmpty();
    }
}
