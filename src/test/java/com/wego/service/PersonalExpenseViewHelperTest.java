package com.wego.service;

import com.wego.dto.request.PersonalExpenseForm;
import com.wego.dto.response.PersonalExpenseItemResponse;
import com.wego.dto.response.PersonalExpenseItemResponse.Source;
import com.wego.dto.response.PersonalExpenseSummaryResponse;
import com.wego.dto.response.PersonalExpenseSummaryResponse.BudgetStatus;
import com.wego.dto.response.TripResponse;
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

/**
 * What the page of a person's own spending shows.
 */
class PersonalExpenseViewHelperTest {

    private static final LocalDate START = LocalDate.of(2026, 4, 10);
    private static final LocalDate END = LocalDate.of(2026, 4, 13);
    private static final String BASE = "/trips/t1";

    private final PersonalExpenseViewHelper helper = new PersonalExpenseViewHelper(new ExpenseChartViewHelper());

    private final TripResponse trip = TripResponse.builder()
            .id(UUID.randomUUID()).baseCurrency("JPY").startDate(START).endDate(END).build();

    private static PersonalExpenseItemResponse mine(UUID id, String name, String amount, String category, LocalDate day) {
        return PersonalExpenseItemResponse.builder().source(Source.MANUAL).id(id).description(name)
                .amount(new BigDecimal(amount)).originalAmount(new BigDecimal(amount)).originalCurrency("JPY")
                .category(category).expenseDate(day).build();
    }

    private static PersonalExpenseItemResponse shared(UUID expense, String name, String amount, String payer, LocalDate day) {
        return PersonalExpenseItemResponse.builder().source(Source.AUTO).tripExpenseId(expense).description(name)
                .amount(new BigDecimal(amount)).originalAmount(new BigDecimal(amount)).originalCurrency("JPY")
                .category("FOOD").paidByName(payer).expenseDate(day).build();
    }

    private static PersonalExpenseSummaryResponse summary(String total, String budget, BudgetStatus status) {
        Map<String, BigDecimal> byCategory = new LinkedHashMap<>();
        byCategory.put("FOOD", new BigDecimal(total));
        Map<LocalDate, BigDecimal> byDay = new LinkedHashMap<>();
        byDay.put(START, new BigDecimal(total));
        byDay.put(START.plusDays(1), BigDecimal.ZERO);
        byDay.put(START.plusDays(2), BigDecimal.ZERO);
        byDay.put(END, BigDecimal.ZERO);
        return PersonalExpenseSummaryResponse.builder()
                .totalAmount(new BigDecimal(total))
                .categoryBreakdown(byCategory).dailyAmounts(byDay)
                .budget(budget != null ? new BigDecimal(budget) : null)
                .budgetStatus(status)
                .build();
    }

    @Nested
    @DisplayName("board")
    class BoardTests {

        @Test
        @DisplayName("days newest first, each with its subtotal; rows without a date last")
        void board_groups() {
            UUID ramen = UUID.randomUUID();
            UUID gift = UUID.randomUUID();
            UUID hotel = UUID.randomUUID();
            List<PersonalExpenseItemResponse> items = List.of(
                    shared(hotel, "飯店", "32000", "美香", START),
                    mine(ramen, "一蘭拉麵", "1500", "FOOD", START.plusDays(1)),
                    mine(gift, "伴手禮", "3000.4", "SHOPPING", START.plusDays(1)),
                    mine(UUID.randomUUID(), "忘了哪天", "500", "OTHER", null));

            PersonalExpenseViewHelper.Board board = helper.board(trip, items, summary("37000", null, BudgetStatus.NONE),
                    BASE, gift, START.plusDays(1));

            assertThat(board.failed()).isFalse();
            assertThat(board.count()).isEqualTo(4);
            assertThat(board.total()).isEqualTo("¥37,000");
            assertThat(board.groups()).extracting(PersonalExpenseViewHelper.Group::date)
                    .containsExactly("04/11 週六", "04/10 週五", "沒有日期");
            assertThat(board.groups()).extracting(PersonalExpenseViewHelper.Group::subtotal)
                    .containsExactly("¥4,500", "¥32,000", "¥500");
            assertThat(board.groups().get(0).rows()).extracting(PersonalExpenseViewHelper.Row::title)
                    .containsExactly("一蘭拉麵", "伴手禮");
            assertThat(board.groups().get(0).rows()).extracting(PersonalExpenseViewHelper.Row::fresh).containsExactly(false, true);
        }

        @Test
        @DisplayName("a personal expense leads to its form; a part of a shared one to that expense, and says who paid")
        void board_rows() {
            UUID ramen = UUID.randomUUID();
            UUID hotel = UUID.randomUUID();
            PersonalExpenseItemResponse foreign = mine(UUID.randomUUID(), "藥妝", "9000", "SHOPPING", START);
            foreign.setOriginalAmount(new BigDecimal("60"));
            foreign.setOriginalCurrency("USD");
            PersonalExpenseItemResponse nameless = mine(UUID.randomUUID(), " ", "100", "TRANSPORT", START);
            PersonalExpenseItemResponse orphan = shared(null, "車票", "200", " ", START);

            List<PersonalExpenseViewHelper.Row> rows = helper.board(trip,
                    List.of(mine(ramen, "一蘭拉麵", "1500", "FOOD", START), shared(hotel, "飯店", "32000", "美香", START),
                            foreign, nameless, orphan),
                    summary("42800", null, BudgetStatus.NONE), BASE, null, START).groups().get(0).rows();

            PersonalExpenseViewHelper.Row own = rows.get(0);
            assertThat(own.id()).isEqualTo(ramen);
            assertThat(own.href()).isEqualTo(BASE + "/personal-expenses/" + ramen + "/edit");
            assertThat(own.shared()).isFalse();
            assertThat(own.sub()).isEqualTo("自己記的");
            assertThat(own.amount()).isEqualTo("¥1,500");
            assertThat(own.icon()).isEqualTo("food");
            assertThat(own.line()).isEqualTo("food");

            PersonalExpenseViewHelper.Row part = rows.get(1);
            assertThat(part.id()).isNull();
            assertThat(part.href()).isEqualTo(BASE + "/expenses/" + hotel);
            assertThat(part.shared()).isTrue();
            assertThat(part.sub()).isEqualTo("美香先付，你的部分");
            assertThat(part.fresh()).isFalse();

            assertThat(rows.get(2).sub()).isEqualTo("自己記的，原本是 $60.00");
            assertThat(rows.get(2).amount()).isEqualTo("¥9,000");
            assertThat(rows.get(3).title()).isEqualTo("交通");
            assertThat(rows.get(4).href()).isEqualTo(BASE + "/expenses");
            assertThat(rows.get(4).sub()).isEqualTo("有人先付，你的部分");
        }

        @Test
        @DisplayName("the pictures: by category, and day by day up to today")
        void board_pictures() {
            PersonalExpenseViewHelper.Board board = helper.board(trip, List.of(mine(UUID.randomUUID(), "拉麵", "1500", "FOOD", START)),
                    summary("1500", null, BudgetStatus.NONE), BASE, null, START.plusDays(1));

            assertThat(board.shares()).extracting(ExpenseChartViewHelper.Share::label).containsExactly("餐飲");
            assertThat(board.daily().days()).hasSize(2);
            assertThat(board.daily().average()).isEqualTo("¥750");
        }

        @Test
        @DisplayName("nothing spent: an empty page, not a failed one")
        void board_empty() {
            PersonalExpenseSummaryResponse nothing = PersonalExpenseSummaryResponse.builder()
                    .totalAmount(BigDecimal.ZERO).categoryBreakdown(Map.of()).dailyAmounts(Map.of())
                    .budgetStatus(BudgetStatus.NONE).build();

            PersonalExpenseViewHelper.Board board = helper.board(trip, List.of(), nothing, BASE, null, START);

            assertThat(board.failed()).isFalse();
            assertThat(board.count()).isZero();
            assertThat(board.total()).isEqualTo("¥0");
            assertThat(board.groups()).isEmpty();
            assertThat(board.shares()).isEmpty();
            assertThat(board.daily().any()).isFalse();
            assertThat(board.budget().set()).isFalse();
        }

        @Test
        @DisplayName("figures that could not be loaded: an empty page that says it failed")
        void board_failed() {
            PersonalExpenseViewHelper.Board board = helper.board(trip, null, null, BASE, null, START);

            assertThat(board.failed()).isTrue();
            assertThat(board.count()).isZero();
            assertThat(board.total()).isEqualTo("¥0");
            assertThat(board.daily().any()).isFalse();
            assertThat(helper.board(trip, List.of(), null, BASE, null, START).failed()).isTrue();
        }
    }

    @Nested
    @DisplayName("budget")
    class BudgetTests {

        private PersonalExpenseViewHelper.Budget budget(String total, String budget, BudgetStatus status) {
            return helper.board(trip, List.of(), summary(total, budget, status), BASE, null, START).budget();
        }

        @Test
        @DisplayName("no budget")
        void budget_none() {
            PersonalExpenseViewHelper.Budget none = budget("5000", null, BudgetStatus.NONE);

            assertThat(none.set()).isFalse();
            assertThat(none.level()).isEqualTo(PersonalExpenseViewHelper.BUDGET_NONE);
            assertThat(none.amount()).isNull();
            assertThat(none.message()).isNull();
        }

        @Test
        @DisplayName("well inside: how much is used and how much is left")
        void budget_ok() {
            PersonalExpenseViewHelper.Budget ok = budget("31000", "50000", BudgetStatus.GREEN);

            assertThat(ok.set()).isTrue();
            assertThat(ok.level()).isEqualTo(PersonalExpenseViewHelper.BUDGET_OK);
            assertThat(ok.amount()).isEqualTo("¥50,000");
            assertThat(ok.percent()).isEqualTo(62);
            assertThat(ok.message()).isEqualTo("已使用 62%，還剩 ¥19,000。");
        }

        @Test
        @DisplayName("four fifths or more: says that the limit is near")
        void budget_near() {
            PersonalExpenseViewHelper.Budget near = budget("47000", "50000", BudgetStatus.YELLOW);

            assertThat(near.level()).isEqualTo(PersonalExpenseViewHelper.BUDGET_NEAR);
            assertThat(near.percent()).isEqualTo(94);
            assertThat(near.message()).isEqualTo("快到預算上限了：已使用 94%，還剩 ¥3,000。");
        }

        @Test
        @DisplayName("used up or exceeded: by how much; the bar is full")
        void budget_over() {
            PersonalExpenseViewHelper.Budget over = budget("52400", "50000", BudgetStatus.RED);
            PersonalExpenseViewHelper.Budget exact = budget("50000", "50000", BudgetStatus.RED);

            assertThat(over.level()).isEqualTo(PersonalExpenseViewHelper.BUDGET_OVER);
            assertThat(over.percent()).isEqualTo(100);
            assertThat(over.message()).isEqualTo("已超出預算 ¥2,400。");
            assertThat(exact.level()).isEqualTo(PersonalExpenseViewHelper.BUDGET_OVER);
            assertThat(exact.message()).isEqualTo("預算剛好用完。");
        }
    }

    @Nested
    @DisplayName("the form")
    class FormTests {

        @Test
        @DisplayName("the currencies start with the trip's own; the days that can be chosen are the trip's")
        void form_view() {
            PersonalExpenseForm form = PersonalExpenseForm.blank("JPY", START);
            form.setAmount(new BigDecimal("4500.50"));
            form.setCurrency("CHF");

            PersonalExpenseViewHelper.FormView view = helper.form(trip, form);

            assertThat(view.currencies()).startsWith("JPY", "TWD").endsWith("CHF").doesNotHaveDuplicates();
            assertThat(view.amount()).isEqualTo("4500.5");
            assertThat(view.firstDay()).isEqualTo(START);
            assertThat(view.lastDay()).isEqualTo(END);
            assertThat(view.period()).isEqualTo("4/10～4/13");
            assertThat(helper.form(trip, PersonalExpenseForm.blank("JPY", START)).amount()).isNull();
        }

        @Test
        @DisplayName("a new expense starts on today during the trip, otherwise on the trip's nearest day")
        void dayFor() {
            assertThat(PersonalExpenseViewHelper.dayFor(trip, START.plusDays(1))).isEqualTo(START.plusDays(1));
            assertThat(PersonalExpenseViewHelper.dayFor(trip, START.minusDays(9))).isEqualTo(START);
            assertThat(PersonalExpenseViewHelper.dayFor(trip, END.plusDays(9))).isEqualTo(END);
            TripResponse undated = TripResponse.builder().baseCurrency("JPY").build();
            assertThat(PersonalExpenseViewHelper.dayFor(undated, START)).isEqualTo(START);
            assertThat(PersonalExpenseViewHelper.period(undated)).isNull();
        }

        @Test
        @DisplayName("a day is one of the trip's from its first to its last; no day at all is allowed")
        void inTrip() {
            assertThat(PersonalExpenseViewHelper.inTrip(trip, START)).isTrue();
            assertThat(PersonalExpenseViewHelper.inTrip(trip, END)).isTrue();
            assertThat(PersonalExpenseViewHelper.inTrip(trip, START.minusDays(1))).isFalse();
            assertThat(PersonalExpenseViewHelper.inTrip(trip, END.plusDays(1))).isFalse();
            assertThat(PersonalExpenseViewHelper.inTrip(trip, null)).isTrue();
        }
    }
}
