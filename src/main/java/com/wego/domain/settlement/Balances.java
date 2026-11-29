package com.wego.domain.settlement;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Where each person of a trip stands: what the expenses left them owing or owed, less what
 * has been paid.
 *
 * The one place this is worked out — the settling page, the statistics and the overview all
 * read the same figures.
 *
 * @contract
 *   - invariant: pure — no repository, no clock, no rounding
 *   - invariant: the balances add up to zero
 *   - calledBy: SettlementService, ExpenseAggregator
 */
public final class Balances {

    /**
     * Money between two people, in the trip's currency.
     *
     * As a share of an expense: `from` owes `to` (who paid for it). As a payment: `from`
     * handed it to `to`.
     *
     * @param from the person owing, or paying
     * @param to the person owed, or paid
     * @param amount how much, positive
     */
    public record Between(UUID from, UUID to, BigDecimal amount) {}

    private Balances() {
    }

    /**
     * @contract
     *   - pre: owed != null, paid != null
     *   - post: positive = is owed money, negative = owes money
     *   - post: a person whose balance is zero is not in the map
     *   - post: an entry between a person and themselves changes nothing
     *
     * @param owed every share of every expense that is not the payer's own
     * @param paid every payment
     * @return each person's balance
     */
    public static Map<UUID, BigDecimal> of(Collection<Between> owed, Collection<Between> paid) {
        Map<UUID, BigDecimal> balances = new HashMap<>();
        for (Between share : owed) {
            move(balances, share.to(), share.from(), share.amount());
        }
        for (Between payment : paid) {
            move(balances, payment.from(), payment.to(), payment.amount());
        }
        balances.values().removeIf(amount -> amount.signum() == 0);
        return balances;
    }

    /** `gains` is owed that much more (or owes that much less); `loses` the other way round. */
    private static void move(Map<UUID, BigDecimal> balances, UUID gains, UUID loses, BigDecimal amount) {
        if (amount == null || gains == null || loses == null || gains.equals(loses)) {
            return;
        }
        balances.merge(gains, amount, BigDecimal::add);
        balances.merge(loses, amount.negate(), BigDecimal::add);
    }
}
