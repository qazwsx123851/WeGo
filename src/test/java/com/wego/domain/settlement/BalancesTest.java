package com.wego.domain.settlement;

import com.wego.domain.settlement.Balances.Between;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link Balances}: where each person stands, from what is owed and what was paid.
 */
@DisplayName("Balances")
class BalancesTest {

    private final UUID ming = UUID.randomUUID();
    private final UUID mika = UUID.randomUUID();
    private final UUID daiki = UUID.randomUUID();

    private static Between between(UUID from, UUID to, String amount) {
        return new Between(from, to, new BigDecimal(amount));
    }

    @Test
    @DisplayName("a share: the one who owes is down, the one who paid is up")
    void owed() {
        Map<UUID, BigDecimal> balances = Balances.of(List.of(between(mika, ming, "100"), between(daiki, ming, "50.5")), List.of());

        assertThat(balances.get(ming)).isEqualByComparingTo("150.5");
        assertThat(balances.get(mika)).isEqualByComparingTo("-100");
        assertThat(balances.get(daiki)).isEqualByComparingTo("-50.5");
    }

    @Test
    @DisplayName("a payment moves the other way: the one who paid is up, the one who received is down")
    void paid() {
        Map<UUID, BigDecimal> balances = Balances.of(
                List.of(between(mika, ming, "100"), between(daiki, ming, "50")),
                List.of(between(mika, ming, "60")));

        assertThat(balances.get(ming)).isEqualByComparingTo("90");
        assertThat(balances.get(mika)).isEqualByComparingTo("-40");
        assertThat(balances.get(daiki)).isEqualByComparingTo("-50");
    }

    @Test
    @DisplayName("someone who owes nothing any more is not listed, whatever the decimals")
    void settled() {
        Map<UUID, BigDecimal> balances = Balances.of(
                List.of(between(mika, ming, "100.00")),
                List.of(between(mika, ming, "100")));

        assertThat(balances).isEmpty();
    }

    @Test
    @DisplayName("a payment between people with no debt between them still counts; more paid than owed turns the debt round")
    void acrossAndOver() {
        Map<UUID, BigDecimal> balances = Balances.of(
                List.of(between(mika, ming, "100")),
                List.of(between(mika, daiki, "30"), between(mika, ming, "120")));

        assertThat(balances.get(mika)).isEqualByComparingTo("50");
        assertThat(balances.get(ming)).isEqualByComparingTo("-20");
        assertThat(balances.get(daiki)).isEqualByComparingTo("-30");
    }

    @Test
    @DisplayName("the balances always add up to nothing")
    void addUpToZero() {
        Map<UUID, BigDecimal> balances = Balances.of(
                List.of(between(mika, ming, "33.33"), between(daiki, ming, "33.34"), between(ming, daiki, "12.1")),
                List.of(between(daiki, mika, "7.77")));

        assertThat(balances.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("an entry between a person and themselves, or without an amount, changes nothing")
    void ignored() {
        Map<UUID, BigDecimal> balances = Balances.of(
                List.of(between(ming, ming, "100"), new Between(mika, ming, null)),
                List.of(between(daiki, daiki, "5")));

        assertThat(balances).isEmpty();
    }
}
