package com.wego.service;

import com.wego.dto.response.TripExpenseSummaryResponse;
import com.wego.service.GlobalExpenseViewHelper.Figure;
import com.wego.service.GlobalExpenseViewHelper.Group;
import com.wego.service.GlobalExpenseViewHelper.Ledger;
import com.wego.service.GlobalExpenseViewHelper.Row;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for GlobalExpenseViewHelper: the expense page across trips.
 */
class GlobalExpenseViewHelperTest {

    private final GlobalExpenseViewHelper helper = new GlobalExpenseViewHelper();

    private TripExpenseSummaryResponse trip(String title, String currency, String total, int count, String balance) {
        return TripExpenseSummaryResponse.builder().tripId(UUID.randomUUID()).tripTitle(title).baseCurrency(currency)
                .totalExpenses(new BigDecimal(total)).expenseCount(count)
                .userBalance(balance != null ? new BigDecimal(balance) : null).build();
    }

    @Test
    @DisplayName("nothing to show: no figures, no groups")
    void ledger_empty() {
        for (Ledger ledger : List.of(helper.ledger(null), helper.ledger(List.of()))) {
            assertThat(ledger.trips()).isZero();
            assertThat(ledger.figures()).isEmpty();
            assertThat(ledger.groups()).isEmpty();
        }
    }

    @Test
    @DisplayName("a trip's row: where it leads, what was spent, and the reader's figure in words")
    void ledger_row() {
        TripExpenseSummaryResponse tokyo = trip("東京四天", "JPY", "149400", 12, "-3200");

        Row row = helper.ledger(List.of(tokyo)).groups().get(0).rows().get(0);

        assertThat(row.href()).isEqualTo("/trips/" + tokyo.getTripId() + "/expenses");
        assertThat(row.title()).isEqualTo("東京四天");
        assertThat(row.sub()).isEqualTo("花了 ¥149,400　12 筆");
        assertThat(row.label()).isEqualTo("還要付");
        assertThat(row.amount()).isEqualTo("¥3,200");
        assertThat(row.tone()).isEqualTo("neg");
    }

    @Test
    @DisplayName("to get back and to pay are not set off against each other")
    void ledger_bothSides() {
        Ledger ledger = helper.ledger(List.of(
                trip("甲", "TWD", "9000", 3, "1500"),
                trip("乙", "TWD", "4000", 2, "-400"),
                trip("丙", "TWD", "2000", 1, "700")));

        assertThat(ledger.figures()).containsExactly(
                new Figure("可以收回", "NT$2,200", "pos"),
                new Figure("還要付", "NT$400", "neg"));
        assertThat(ledger.groups()).extracting(Group::key).containsExactly("open");
        assertThat(ledger.groups().get(0).rows()).extracting(Row::title).containsExactly("甲", "乙", "丙");
    }

    @Test
    @DisplayName("each currency has its own figures: nothing is converted")
    void ledger_perCurrency() {
        Ledger ledger = helper.ledger(List.of(
                trip("東京", "JPY", "149400", 12, "5000"),
                trip("台南", "TWD", "9000", 3, "-1200"),
                trip("大阪", "JPY", "80000", 6, "-2000")));

        assertThat(ledger.figures()).containsExactly(
                new Figure("可以收回", "¥5,000", "pos"),
                new Figure("還要付", "¥2,000", "neg"),
                new Figure("還要付", "NT$1,200", "neg"));
    }

    @Test
    @DisplayName("a trip where the reader neither gets nor pays goes to its own group, without a figure")
    void ledger_even() {
        Ledger ledger = helper.ledger(List.of(
                trip("甲", "TWD", "9000", 3, "1500"),
                trip("乙", "TWD", "4000", 2, "0"),
                trip("丙", "TWD", "100", 1, null)));

        assertThat(ledger.trips()).isEqualTo(3);
        assertThat(ledger.groups()).extracting(Group::key).containsExactly("open", "even");
        Group even = ledger.groups().get(1);
        assertThat(even.title()).isEqualTo("沒有要收或要付的");
        assertThat(even.rows()).extracting(Row::title).containsExactly("乙", "丙");
        assertThat(even.rows()).allSatisfy(row -> {
            assertThat(row.label()).isNull();
            assertThat(row.amount()).isNull();
            assertThat(row.tone()).isNull();
        });
    }

    @Test
    @DisplayName("everything even: no figures at all")
    void ledger_allEven() {
        Ledger ledger = helper.ledger(List.of(trip("甲", "TWD", "9000", 3, "0")));

        assertThat(ledger.figures()).isEmpty();
        assertThat(ledger.groups()).extracting(Group::key).containsExactly("even");
    }

    @Test
    @DisplayName("less than the currency's smallest coin counts as even")
    void ledger_roundsBeforeJudging() {
        Ledger ledger = helper.ledger(List.of(
                trip("日圓", "JPY", "1000", 3, "0.33"),
                trip("美元", "USD", "100", 3, "0.33")));

        assertThat(ledger.groups().get(0).rows()).extracting(Row::title).containsExactly("美元");
        assertThat(ledger.groups().get(0).rows().get(0).amount()).isEqualTo("$0.33");
        assertThat(ledger.groups().get(1).rows()).extracting(Row::title).containsExactly("日圓");
    }
}
