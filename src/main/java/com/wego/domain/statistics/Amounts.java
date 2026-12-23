package com.wego.domain.statistics;

import com.wego.entity.Expense;
import com.wego.entity.ExpenseSplit;
import com.wego.entity.Payment;

import java.math.BigDecimal;

/**
 * How much a record counts for in the currency the figures are worked out in.
 *
 * Records keep the amount in the currency they were entered in. Figures that add records
 * up (statistics, who owes whom) need them in one currency, and ask this instead of
 * reading the amount — so nobody has to make a copy of a record with another amount in it.
 */
public interface Amounts {

    /** The amounts as they were recorded: for records that are all in one currency. */
    Amounts AS_RECORDED = new Amounts() {
        @Override
        public BigDecimal of(Expense expense) {
            return expense.getAmount();
        }

        @Override
        public BigDecimal of(ExpenseSplit share, Expense expense) {
            return share.getAmount();
        }

        @Override
        public BigDecimal of(Payment payment) {
            return payment.getAmount();
        }
    };

    /**
     * @contract
     *   - pre: expense != null
     *   - post: the whole expense, in the figures' currency
     */
    BigDecimal of(Expense expense);

    /**
     * @contract
     *   - pre: share != null; expense is the expense the share is of
     *   - post: one person's share of it, in the figures' currency
     */
    BigDecimal of(ExpenseSplit share, Expense expense);

    /**
     * @contract
     *   - pre: payment != null
     *   - post: the payment, in the figures' currency
     */
    BigDecimal of(Payment payment);
}
