package com.wego.service;

import com.wego.dto.response.CategoryBreakdownResponse;
import com.wego.dto.response.ExpenseResponse;
import com.wego.dto.response.MemberStatisticsResponse;
import com.wego.dto.response.TrendResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * The pictures of spending: the figures and the coordinates the templates draw.
 */
class ExpenseChartViewHelperTest {

    private static final LocalDate START = LocalDate.of(2026, 4, 10); // a Friday
    private static final LocalDate END = LocalDate.of(2026, 4, 13);

    private final ExpenseChartViewHelper helper = new ExpenseChartViewHelper();

    private static Map<LocalDate, BigDecimal> days(Object... dayAndAmount) {
        Map<LocalDate, BigDecimal> amounts = new LinkedHashMap<>();
        for (int i = 0; i < dayAndAmount.length; i += 2) {
            amounts.put((LocalDate) dayAndAmount[i], new BigDecimal((String) dayAndAmount[i + 1]));
        }
        return amounts;
    }

    @Nested
    @DisplayName("shares: where the money went")
    class Shares {

        @Test
        @DisplayName("largest first, laid end to end from 0 to 100, each with its amount and part")
        void shares_largestFirst() {
            Map<String, BigDecimal> byCategory = new LinkedHashMap<>();
            byCategory.put("FOOD", new BigDecimal("3000"));
            byCategory.put("ACCOMMODATION", new BigDecimal("6000"));
            byCategory.put("TRANSPORT", new BigDecimal("1000"));

            List<ExpenseChartViewHelper.Share> shares = ExpenseChartViewHelper.shares(byCategory, "JPY");

            assertThat(shares).extracting(ExpenseChartViewHelper.Share::label).containsExactly("住宿", "餐飲", "交通");
            assertThat(shares).extracting(ExpenseChartViewHelper.Share::amount).containsExactly("¥6,000", "¥3,000", "¥1,000");
            assertThat(shares).extracting(ExpenseChartViewHelper.Share::percent).containsExactly("60%", "30%", "10%");
            assertThat(shares).extracting(ExpenseChartViewHelper.Share::x).containsExactly(0.0, 60.0, 90.0);
            assertThat(shares).extracting(ExpenseChartViewHelper.Share::width).containsExactly(60.0, 30.0, 10.0);
            assertThat(shares).extracting(ExpenseChartViewHelper.Share::line).containsExactly("stay", "food", "move");
        }

        @Test
        @DisplayName("categories that look the same are one piece: anything unknown is 其他")
        void shares_mergesWhatLooksTheSame() {
            Map<String, BigDecimal> byCategory = new LinkedHashMap<>();
            byCategory.put("OTHER", new BigDecimal("100"));
            byCategory.put("SOUVENIR", new BigDecimal("200"));
            byCategory.put("", new BigDecimal("300"));
            byCategory.put("food", new BigDecimal("400"));

            List<ExpenseChartViewHelper.Share> shares = ExpenseChartViewHelper.shares(byCategory, "TWD");

            assertThat(shares).extracting(ExpenseChartViewHelper.Share::label).containsExactly("其他", "餐飲");
            assertThat(shares).extracting(ExpenseChartViewHelper.Share::amount).containsExactly("NT$600", "NT$400");
        }

        @Test
        @DisplayName("a part too small to round to one percent says so; nothing spent is no pieces")
        void shares_smallAndNone() {
            Map<String, BigDecimal> byCategory = new LinkedHashMap<>();
            byCategory.put("ACCOMMODATION", new BigDecimal("99700"));
            byCategory.put("HEALTH", new BigDecimal("300"));
            byCategory.put("FOOD", BigDecimal.ZERO);

            assertThat(ExpenseChartViewHelper.shares(byCategory, "JPY"))
                    .extracting(ExpenseChartViewHelper.Share::percent).containsExactly("100%", "<1%");
            assertThat(ExpenseChartViewHelper.shares(Map.of("FOOD", BigDecimal.ZERO), "JPY")).isEmpty();
            assertThat(ExpenseChartViewHelper.shares(null, "JPY")).isEmpty();
        }
    }

    @Nested
    @DisplayName("daily: how much each day")
    class DailyBars {

        @Test
        @DisplayName("from the trip's first day to today: days still to come are not drawn")
        void daily_untilToday() {
            ExpenseChartViewHelper.Daily daily = helper.daily(
                    days(START, "4000", START.plusDays(1), "8000"), START, END, START.plusDays(2), "JPY");

            assertThat(daily.any()).isTrue();
            assertThat(daily.days()).hasSize(3);
            assertThat(daily.days()).extracting(ExpenseChartViewHelper.Day::label).containsExactly("4/10", "4/11", "4/12");
            assertThat(daily.width()).isEqualTo(30.0);
            // the highest day fills the picture, the other is half of it, a day without spending has no bar
            assertThat(daily.days()).extracting(ExpenseChartViewHelper.Day::height).containsExactly(50.0, 100.0, 0.0);
            assertThat(daily.days()).extracting(ExpenseChartViewHelper.Day::y).containsExactly(50.0, 0.0, 100.0);
            assertThat(daily.days()).extracting(ExpenseChartViewHelper.Day::x).containsExactly(2.0, 12.0, 22.0);
            assertThat(daily.days()).extracting(ExpenseChartViewHelper.Day::today).containsExactly(false, false, true);
            assertThat(daily.days().get(1).name()).isEqualTo("4/11（六） ¥8,000");
            assertThat(daily.days().get(2).name()).isEqualTo("4/12（日） 沒有花費");
        }

        @Test
        @DisplayName("the average is over the days shown; the line sits at its height")
        void daily_average() {
            ExpenseChartViewHelper.Daily daily = helper.daily(
                    days(START, "4000", START.plusDays(1), "8000"), START, END, START.plusDays(2), "JPY");

            assertThat(daily.average()).isEqualTo("¥4,000");
            assertThat(daily.averageY()).isCloseTo(50.0, within(0.01));
            assertThat(daily.peak()).isEqualTo("¥8,000");
            assertThat(daily.peakDay()).isEqualTo("4/11（六）");
            assertThat(daily.summary()).isEqualTo("3 天，平均每天 ¥4,000；花最多的是 4/11（六），¥8,000。");
        }

        @Test
        @DisplayName("after the trip: to its last day, not to today")
        void daily_afterTheTrip() {
            ExpenseChartViewHelper.Daily daily = helper.daily(days(START, "4000"), START, END, END.plusDays(30), "JPY");

            assertThat(daily.days()).hasSize(4);
            assertThat(daily.days()).extracting(ExpenseChartViewHelper.Day::today).containsOnly(false);
            assertThat(daily.average()).isEqualTo("¥1,000");
        }

        @Test
        @DisplayName("spending before the trip starts or after today is still shown")
        void daily_outsideTheUsualRange() {
            ExpenseChartViewHelper.Daily daily = helper.daily(
                    days(START.minusDays(2), "500", START.plusDays(3), "1500"), START, END, START, "JPY");

            assertThat(daily.days()).hasSize(6);
            assertThat(daily.days().get(0).label()).isEqualTo("4/8");
            assertThat(daily.days().get(5).label()).isEqualTo("4/13");
        }

        @Test
        @DisplayName("before the trip, with nothing but a booking paid: only the days up to that one")
        void daily_beforeTheTrip() {
            ExpenseChartViewHelper.Daily daily = helper.daily(days(START.minusDays(20), "30000"), START, END,
                    START.minusDays(10), "JPY");

            assertThat(daily.days()).hasSize(11);
            assertThat(daily.days()).filteredOn(day -> day.height() > 0).hasSize(1);
        }

        @Test
        @DisplayName("a small amount next to a large one still has a bar that can be seen")
        void daily_smallestBar() {
            ExpenseChartViewHelper.Daily daily = helper.daily(
                    days(START, "100000", START.plusDays(1), "10"), START, END, END, "JPY");

            assertThat(daily.days().get(1).height()).isEqualTo(ExpenseChartViewHelper.MIN_BAR);
        }

        @Test
        @DisplayName("up to 14 days every day is named; beyond that every other one, from the first")
        void daily_labels() {
            ExpenseChartViewHelper.Daily two = helper.daily(days(START, "100"), START, START.plusDays(13), START.plusDays(13), "JPY");
            ExpenseChartViewHelper.Daily three = helper.daily(days(START, "100"), START, START.plusDays(14), START.plusDays(14), "JPY");

            assertThat(two.days()).hasSize(14);
            assertThat(two.days()).extracting(ExpenseChartViewHelper.Day::label).doesNotContain("");
            assertThat(three.days()).hasSize(15);
            assertThat(three.days().get(0).label()).isEqualTo("4/10");
            assertThat(three.days().get(1).label()).isEmpty();
            assertThat(three.days().get(2).label()).isEqualTo("4/12");
            assertThat(three.days().get(14).label()).isEqualTo("4/24");
        }

        @Test
        @DisplayName("a currency with cents keeps them")
        void daily_cents() {
            ExpenseChartViewHelper.Daily daily = helper.daily(days(START, "12.5"), START, START, START, "USD");

            assertThat(daily.average()).isEqualTo("$12.50");
            assertThat(daily.days().get(0).name()).isEqualTo("4/10（五） $12.50");
        }

        @Test
        @DisplayName("nothing spent, or no amounts at all: nothing to draw")
        void daily_nothing() {
            assertThat(helper.daily(days(START, "0"), START, END, START, "JPY").any()).isFalse();
            assertThat(helper.daily(null, START, END, START, "JPY").any()).isFalse();
            assertThat(helper.daily(Map.of(), null, null, null, "JPY").days()).isEmpty();
        }

        @Test
        @DisplayName("a trip without dates: from the first to the last day with spending")
        void daily_withoutTripDates() {
            ExpenseChartViewHelper.Daily daily = helper.daily(
                    days(START, "100", START.plusDays(2), "300"), null, null, null, "JPY");

            assertThat(daily.days()).hasSize(3);
            assertThat(daily.average()).isEqualTo("¥133");
        }
    }

    @Nested
    @DisplayName("stats: the three pictures together")
    class StatsTests {

        private final UUID ming = UUID.randomUUID();
        private final UUID mika = UUID.randomUUID();
        private final UUID daiki = UUID.randomUUID();
        private final TripResponse trip = TripResponse.builder()
                .id(UUID.randomUUID()).baseCurrency("JPY").startDate(START).endDate(END)
                .members(List.of(
                        TripResponse.MemberSummary.builder().userId(ming).nickname("小明").role(Role.OWNER).build(),
                        TripResponse.MemberSummary.builder().userId(mika).nickname("美香").role(Role.EDITOR).build(),
                        TripResponse.MemberSummary.builder().userId(daiki).nickname("大輝").role(Role.VIEWER).isGhost(true).build()))
                .build();

        private MemberStatisticsResponse.MemberItem paid(UUID id, String name, String amount, int count, boolean ghost) {
            return MemberStatisticsResponse.MemberItem.builder().userId(id).nickname(name)
                    .totalPaid(new BigDecimal(amount)).expenseCount(count).isGhost(ghost).build();
        }

        @Test
        @DisplayName("from the statistics service's figures")
        void stats_fromTheService() {
            CategoryBreakdownResponse categories = CategoryBreakdownResponse.builder().categories(List.of(
                    CategoryBreakdownResponse.CategoryItem.builder().category("FOOD").amount(new BigDecimal("3000")).build(),
                    CategoryBreakdownResponse.CategoryItem.builder().category("ACCOMMODATION").amount(new BigDecimal("9000")).build()))
                    .build();
            TrendResponse trend = TrendResponse.builder().dataPoints(List.of(
                    TrendResponse.TrendItem.builder().date(START).amount(new BigDecimal("9000")).build(),
                    TrendResponse.TrendItem.builder().date(START.plusDays(1)).amount(new BigDecimal("3000")).build()))
                    .build();
            MemberStatisticsResponse members = MemberStatisticsResponse.builder().members(List.of(
                    paid(mika, "美香", "3000", 1, false), paid(ming, "小明", "9000", 2, false),
                    paid(daiki, "大輝", "0", 0, true)))
                    .build();

            ExpenseChartViewHelper.Stats stats = helper.stats(categories, trend, members, trip, START.plusDays(1));

            assertThat(stats.any()).isTrue();
            assertThat(stats.shares()).extracting(ExpenseChartViewHelper.Share::label).containsExactly("住宿", "餐飲");
            assertThat(stats.daily().days()).hasSize(2);
            // who paid: largest first; someone who paid nothing is left out; the avatar colour is the member's
            assertThat(stats.payers()).extracting(ExpenseChartViewHelper.Payer::name).containsExactly("小明", "美香");
            assertThat(stats.payers()).extracting(ExpenseChartViewHelper.Payer::paid).containsExactly("¥9,000", "¥3,000");
            assertThat(stats.payers()).extracting(ExpenseChartViewHelper.Payer::count).containsExactly("2 筆", "1 筆");
            assertThat(stats.payers()).extracting(ExpenseChartViewHelper.Payer::percent).containsExactly("75%", "25%");
            assertThat(stats.payers()).extracting(ExpenseChartViewHelper.Payer::width).containsExactly(75.0, 25.0);
            assertThat(stats.payers()).extracting(ExpenseChartViewHelper.Payer::tone).containsExactly(0, 1);
        }

        @Test
        @DisplayName("figures that could not be worked out leave their part empty; the others still show")
        void stats_missingParts() {
            TrendResponse trend = TrendResponse.builder().dataPoints(List.of(
                    TrendResponse.TrendItem.builder().date(START).amount(new BigDecimal("9000")).build())).build();

            ExpenseChartViewHelper.Stats stats = helper.stats(null, trend, null, trip, START);

            assertThat(stats.shares()).isEmpty();
            assertThat(stats.payers()).isEmpty();
            assertThat(stats.daily().any()).isTrue();
            assertThat(stats.any()).isTrue();
            assertThat(helper.stats(null, null, null, trip, START).any()).isFalse();
        }

        @Test
        @DisplayName("from a list of expenses in the trip's currency (the sample trip)")
        void stats_fromExpenses() {
            List<ExpenseResponse> expenses = List.of(
                    ExpenseResponse.builder().amount(new BigDecimal("6000")).category("ACCOMMODATION").expenseDate(START)
                            .paidBy(ming).paidByName("小明").build(),
                    ExpenseResponse.builder().amount(new BigDecimal("3000")).category("FOOD").expenseDate(START)
                            .paidBy(daiki).paidByName("大輝").paidByIsGhost(true).build(),
                    ExpenseResponse.builder().amount(new BigDecimal("1000")).category("FOOD").expenseDate(null)
                            .paidBy(ming).paidByName("小明").build());

            ExpenseChartViewHelper.Stats stats = helper.statsOf(expenses, trip, START);

            assertThat(stats.shares()).extracting(ExpenseChartViewHelper.Share::amount).containsExactly("¥6,000", "¥4,000");
            // the expense without a date is in the totals, not in a day
            assertThat(stats.daily().days()).hasSize(1);
            assertThat(stats.daily().peak()).isEqualTo("¥9,000");
            assertThat(stats.payers()).extracting(ExpenseChartViewHelper.Payer::name).containsExactly("小明", "大輝");
            assertThat(stats.payers()).extracting(ExpenseChartViewHelper.Payer::paid).containsExactly("¥7,000", "¥3,000");
            assertThat(stats.payers()).extracting(ExpenseChartViewHelper.Payer::count).containsExactly("2 筆", "1 筆");
            assertThat(stats.payers()).extracting(ExpenseChartViewHelper.Payer::ghost).containsExactly(false, true);
            assertThat(stats.payers()).extracting(ExpenseChartViewHelper.Payer::tone).containsExactly(0, 2);
            assertThat(helper.statsOf(null, trip, START).any()).isFalse();
        }
    }
}
