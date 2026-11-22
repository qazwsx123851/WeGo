package com.wego.service;

import com.wego.dto.request.ExpenseForm;
import com.wego.dto.response.ExpenseResponse;
import com.wego.dto.response.ExpenseSplitResponse;
import com.wego.dto.response.SettlementResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.Role;
import com.wego.entity.SplitType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for ExpenseViewHelper.
 *
 * @contract
 *   - The page: days newest first, the expense recorded last first within a day, one
 *     subtotal per currency, where an expense without a date goes
 *   - The summary: the viewer's balance in words, how many payments are open, what is said
 *     when a rate could not be looked up
 *   - An expense's details: how it is shared, who may delete it
 *   - What the form shows: the people, the currencies, the way of sharing in a word
 */
@DisplayName("ExpenseViewHelper")
class ExpenseViewHelperTest {

    private static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");
    private static final LocalDate TODAY = LocalDate.of(2026, 4, 11);
    private static final String BASE = "/trips/t1";

    private final ExpenseViewHelper helper = new ExpenseViewHelper();

    private UUID ming;
    private UUID mika;
    private UUID daiki;
    private TripResponse trip;

    @BeforeEach
    void setUp() {
        ming = UUID.randomUUID();
        mika = UUID.randomUUID();
        daiki = UUID.randomUUID();
        trip = TripResponse.builder()
                .id(UUID.randomUUID())
                .title("東京")
                .baseCurrency("JPY")
                .members(List.of(member(ming, "小明", Role.OWNER, false), member(mika, "美香", Role.EDITOR, false),
                        member(daiki, "大輝", Role.VIEWER, true)))
                .build();
    }

    private static TripResponse.MemberSummary member(UUID id, String name, Role role, boolean ghost) {
        return TripResponse.MemberSummary.builder().userId(id).nickname(name).role(role).isGhost(ghost).build();
    }

    private ExpenseSplitResponse share(UUID person, String name, String amount) {
        return ExpenseSplitResponse.builder().userId(person).userNickname(name).amount(new BigDecimal(amount)).build();
    }

    private ExpenseResponse expense(String title, String amount, LocalDate date, int recordedMinute) {
        BigDecimal each = new BigDecimal(amount).divide(BigDecimal.valueOf(3), 2, java.math.RoundingMode.HALF_UP);
        return ExpenseResponse.builder()
                .id(UUID.randomUUID())
                .tripId(trip.getId())
                .description(title)
                .amount(new BigDecimal(amount))
                .currency("JPY")
                .paidBy(ming)
                .paidByName("小明")
                .splitType(SplitType.EQUAL)
                .splits(new ArrayList<>(List.of(share(ming, "小明", each.toPlainString()),
                        share(mika, "美香", each.toPlainString()), share(daiki, "大輝", each.toPlainString()))))
                .category("FOOD")
                .expenseDate(date)
                .createdBy(ming)
                .createdAt(Instant.parse("2026-04-10T03:00:00Z").plusSeconds(recordedMinute * 60L))
                .build();
    }

    private SettlementResponse settlement(String total, Map<UUID, BigDecimal> balances, int open) {
        List<SettlementResponse.SettlementItemResponse> items = new ArrayList<>();
        for (int i = 0; i < open; i++) {
            items.add(SettlementResponse.SettlementItemResponse.builder().amount(BigDecimal.TEN).build());
        }
        return SettlementResponse.builder()
                .totalExpenses(new BigDecimal(total))
                .baseCurrency("JPY")
                .settlements(items)
                .userBalances(balances)
                .conversionWarnings(new ArrayList<>())
                .build();
    }

    private ExpenseViewHelper.Board board(List<ExpenseResponse> expenses, SettlementResponse settlement, UUID viewer) {
        return helper.board(trip, expenses, settlement, viewer, BASE, null, TODAY, TAIPEI);
    }

    @Nested
    @DisplayName("board")
    class BoardTests {

        @Test
        @DisplayName("days newest first; within a day the expense recorded last comes first")
        void board_order() {
            ExpenseResponse ramen = expense("一蘭拉麵", "4500", LocalDate.of(2026, 4, 10), 1);
            ExpenseResponse ticket = expense("晴空塔門票", "9300", LocalDate.of(2026, 4, 10), 5);
            ExpenseResponse hotel = expense("飯店", "60000", LocalDate.of(2026, 4, 11), 2);

            ExpenseViewHelper.Board board = board(List.of(ramen, ticket, hotel), null, ming);

            assertThat(board.count()).isEqualTo(3);
            assertThat(board.groups()).extracting(ExpenseViewHelper.Group::date).containsExactly("04/11 週六", "04/10 週五");
            assertThat(board.groups().get(1).rows()).extracting(ExpenseViewHelper.Row::title)
                    .containsExactly("晴空塔門票", "一蘭拉麵");
            assertThat(board.groups().get(1).subtotal()).isEqualTo("¥13,800");
        }

        @Test
        @DisplayName("a row says who paid and how it is shared, and leads to the expense")
        void board_row() {
            ExpenseResponse ramen = expense("一蘭拉麵", "4500", LocalDate.of(2026, 4, 10), 1);

            ExpenseViewHelper.Row row = board(List.of(ramen), null, ming).groups().get(0).rows().get(0);

            assertThat(row.id()).isEqualTo(ramen.getId());
            assertThat(row.sub()).isEqualTo("小明先付，3 人均分");
            assertThat(row.amount()).isEqualTo("¥4,500");
            assertThat(row.icon()).isEqualTo("food");
            assertThat(row.line()).isEqualTo("food");
            assertThat(row.href()).isEqualTo(BASE + "/expenses/" + ramen.getId());
            assertThat(row.fresh()).isFalse();
        }

        @Test
        @DisplayName("the ways of sharing other than equally are named; a payer who left is not left blank")
        void board_row_otherWays() {
            ExpenseResponse byPercent = expense("計程車", "3000", LocalDate.of(2026, 4, 10), 1);
            byPercent.setSplitType(SplitType.PERCENTAGE);
            ExpenseResponse byAmount = expense("藥妝", "8000", LocalDate.of(2026, 4, 10), 2);
            byAmount.setSplitType(SplitType.CUSTOM);
            ExpenseResponse byShares = expense("超市", "2000", LocalDate.of(2026, 4, 10), 3);
            byShares.setSplitType(SplitType.SHARES);
            byShares.setPaidByName(" ");

            List<ExpenseViewHelper.Row> rows = board(List.of(byPercent, byAmount, byShares), null, ming).groups().get(0).rows();

            assertThat(rows).extracting(ExpenseViewHelper.Row::sub)
                    .containsExactly("已離開的成員先付，依份數", "小明先付，各自金額", "小明先付，依百分比");
        }

        @Test
        @DisplayName("the subtotal of a day with two currencies is one sum per currency, never added together")
        void board_subtotal_perCurrency() {
            ExpenseResponse ramen = expense("一蘭拉麵", "4500", LocalDate.of(2026, 4, 10), 1);
            ExpenseResponse bubbleTea = expense("珍珠奶茶", "1200", LocalDate.of(2026, 4, 10), 2);
            bubbleTea.setCurrency("TWD");
            ExpenseResponse soba = expense("蕎麥麵", "1500", LocalDate.of(2026, 4, 10), 3);

            ExpenseViewHelper.Group day = board(List.of(ramen, bubbleTea, soba), null, ming).groups().get(0);

            assertThat(day.subtotal()).isEqualTo("¥6,000＋NT$1,200");
            assertThat(day.rows().get(1).amount()).isEqualTo("NT$1,200");
        }

        @Test
        @DisplayName("an expense without a date is listed under the day it was recorded, in the viewer's time zone")
        void board_undated_usesTheDayItWasRecorded() {
            ExpenseResponse late = expense("宵夜", "900", null, 0);
            // 2026-04-10 16:30 UTC is already the 11th in Taipei
            late.setCreatedAt(Instant.parse("2026-04-10T16:30:00Z"));

            assertThat(board(List.of(late), null, ming).groups()).extracting(ExpenseViewHelper.Group::date)
                    .containsExactly("04/11 週六");
            assertThat(helper.board(trip, List.of(late), null, ming, BASE, null, TODAY, ZoneId.of("UTC")).groups())
                    .extracting(ExpenseViewHelper.Group::date).containsExactly("04/10 週五");
        }

        @Test
        @DisplayName("an expense with neither a date nor a time of recording goes last, under 沒有日期")
        void board_withoutAnyDate() {
            ExpenseResponse dated = expense("一蘭拉麵", "4500", LocalDate.of(2026, 4, 10), 1);
            ExpenseResponse lost = expense("不知道哪天", "100", null, 0);
            lost.setCreatedAt(null);

            assertThat(board(List.of(lost, dated), null, ming).groups()).extracting(ExpenseViewHelper.Group::date)
                    .containsExactly("04/10 週五", "沒有日期");
        }

        @Test
        @DisplayName("a day of another year is written with its year")
        void board_otherYear() {
            ExpenseResponse old = expense("去年的訂金", "20000", LocalDate.of(2025, 12, 30), 1);

            assertThat(board(List.of(old), null, ming).groups().get(0).date()).isEqualTo("2025/12/30 週二");
        }

        @Test
        @DisplayName("the expense that was just saved is marked")
        void board_fresh() {
            ExpenseResponse ramen = expense("一蘭拉麵", "4500", LocalDate.of(2026, 4, 10), 1);
            ExpenseResponse soba = expense("蕎麥麵", "1500", LocalDate.of(2026, 4, 10), 2);

            ExpenseViewHelper.Board board = helper.board(trip, List.of(ramen, soba), null, ming, BASE, ramen.getId(), TODAY, TAIPEI);

            assertThat(board.groups().get(0).rows()).extracting(ExpenseViewHelper.Row::fresh).containsExactly(false, true);
        }

        @Test
        @DisplayName("nothing recorded: no groups, and the summary says what will appear")
        void board_empty() {
            ExpenseViewHelper.Board board = board(List.of(), null, ming);

            assertThat(board.count()).isZero();
            assertThat(board.groups()).isEmpty();
            assertThat(board.summary().any()).isFalse();
            assertThat(board.summary().total()).isEqualTo("¥0");
            assertThat(board.summary().balance()).isNull();
            assertThat(board.summary().balanceLabel()).isEqualTo("記下第一筆之後，這裡會算出誰該付給誰");
            assertThat(board.summary().settled()).isFalse();
        }
    }

    @Nested
    @DisplayName("summary")
    class SummaryTests {

        private ExpenseViewHelper.Summary summary(SettlementResponse settlement, UUID viewer) {
            return board(List.of(expense("一蘭拉麵", "4500", LocalDate.of(2026, 4, 10), 1)), settlement, viewer).summary();
        }

        @Test
        @DisplayName("someone who is owed: 你可以收回 and the amount")
        void summary_toGetBack() {
            ExpenseViewHelper.Summary summary = summary(
                    settlement("149400", Map.of(ming, new BigDecimal("12400.4")), 2), ming);

            assertThat(summary.total()).isEqualTo("¥149,400");
            assertThat(summary.perPerson()).isEqualTo("¥49,800");
            assertThat(summary.people()).isEqualTo(3);
            assertThat(summary.balanceLabel()).isEqualTo("你可以收回");
            assertThat(summary.balance()).isEqualTo("¥12,400");
            assertThat(summary.balanceTone()).isEqualTo("pos");
            assertThat(summary.open()).isEqualTo(2);
            assertThat(summary.settled()).isFalse();
            assertThat(summary.warning()).isNull();
        }

        @Test
        @DisplayName("someone who owes: 你還要付 and the amount without a minus sign")
        void summary_toPay() {
            ExpenseViewHelper.Summary summary = summary(
                    settlement("149400", Map.of(mika, new BigDecimal("-8200")), 1), mika);

            assertThat(summary.balanceLabel()).isEqualTo("你還要付");
            assertThat(summary.balance()).isEqualTo("¥8,200");
            assertThat(summary.balanceTone()).isEqualTo("neg");
        }

        @Test
        @DisplayName("even: says so, without an amount; with no payments open the trip is settled")
        void summary_even() {
            ExpenseViewHelper.Summary summary = summary(settlement("4500", Map.of(ming, new BigDecimal("0.004")), 0), ming);

            assertThat(summary.balanceLabel()).isEqualTo("你沒有要收或要付的錢");
            assertThat(summary.balance()).isNull();
            assertThat(summary.balanceTone()).isNull();
            assertThat(summary.settled()).isTrue();
        }

        @Test
        @DisplayName("a viewer who is not in the balances (the service left them out) stands even")
        void summary_viewerNotInBalances() {
            assertThat(summary(settlement("4500", Map.of(ming, new BigDecimal("3000")), 1), daiki).balance()).isNull();
            assertThat(summary(settlement("4500", Map.of(ming, new BigDecimal("3000")), 1), null).balance()).isNull();
        }

        @Test
        @DisplayName("a rate that could not be looked up is said in one sentence written for people")
        void summary_warning() {
            SettlementResponse settlement = settlement("4500", Map.of(), 0);
            settlement.setConversionWarnings(List.of("Exchange rate unavailable for USD -> JPY, using 1:1"));

            assertThat(summary(settlement, ming).warning())
                    .isEqualTo("有外幣現在查不到匯率，總支出與結餘先照原本的數字算，可能不準。")
                    .doesNotContain("Exchange");
        }

        @Test
        @DisplayName("a currency with decimals keeps them")
        void summary_decimals() {
            trip.setBaseCurrency("USD");

            ExpenseViewHelper.Summary summary = summary(settlement("100", Map.of(ming, new BigDecimal("33.335")), 1), ming);

            assertThat(summary.total()).isEqualTo("$100.00");
            assertThat(summary.perPerson()).isEqualTo("$33.33");
            assertThat(summary.balance()).isEqualTo("$33.34");
        }
    }

    @Nested
    @DisplayName("detail")
    class DetailTests {

        @Test
        @DisplayName("an equal share says what each person pays; the links start at the trip's base")
        void detail_equal() {
            ExpenseResponse ramen = expense("一蘭拉麵", "4500", LocalDate.of(2026, 4, 10), 1);
            ramen.setNote("含服務費");
            ramen.getSplits().get(1).setSettled(true);

            ExpenseViewHelper.Detail detail = helper.detail(trip, ramen, null, ming, true, true, BASE);

            assertThat(detail.title()).isEqualTo("一蘭拉麵");
            assertThat(detail.amount()).isEqualTo("¥4,500");
            assertThat(detail.category()).isEqualTo("餐飲");
            assertThat(detail.payer()).isEqualTo("小明");
            assertThat(detail.payerTone()).isZero();
            assertThat(detail.sharing()).isEqualTo("3 人均分，每人 ¥1,500");
            assertThat(detail.shares()).extracting(ExpenseViewHelper.Share::name).containsExactly("小明", "美香", "大輝");
            assertThat(detail.shares()).extracting(ExpenseViewHelper.Share::tone).containsExactly(0, 1, 2);
            assertThat(detail.shares()).extracting(ExpenseViewHelper.Share::amount).containsOnly("¥1,500");
            assertThat(detail.shares()).extracting(ExpenseViewHelper.Share::settled).containsExactly(false, true, false);
            assertThat(detail.date()).isEqualTo("2026/04/10 週五");
            assertThat(detail.note()).isEqualTo("含服務費");
            assertThat(detail.foreign()).isNull();
            assertThat(detail.stopName()).isNull();
            assertThat(detail.stopHref()).isNull();
            assertThat(detail.listHref()).isEqualTo(BASE + "/expenses");
            assertThat(detail.editHref()).isEqualTo(BASE + "/expenses/" + ramen.getId() + "/edit");
            assertThat(detail.deleteHref()).isEqualTo(BASE + "/expenses/" + ramen.getId() + "/delete");
        }

        @Test
        @DisplayName("the shares follow the trip's order of people, whatever order the expense has them in; someone who left comes last")
        void detail_sharesOrder() {
            ExpenseResponse dinner = expense("晚餐", "9000", LocalDate.of(2026, 4, 10), 1);
            dinner.setSplitType(SplitType.CUSTOM);
            dinner.setSplits(List.of(share(UUID.randomUUID(), null, "1000"), share(daiki, "大輝", "2000"),
                    share(ming, "小明", "5000"), share(mika, "美香", "1000")));

            ExpenseViewHelper.Detail detail = helper.detail(trip, dinner, null, ming, true, true, BASE);

            assertThat(detail.shares()).extracting(ExpenseViewHelper.Share::name)
                    .containsExactly("小明", "美香", "大輝", "已離開的成員");
            assertThat(detail.shares()).extracting(ExpenseViewHelper.Share::amount)
                    .containsExactly("¥5,000", "¥1,000", "¥2,000", "¥1,000");
        }

        @Test
        @DisplayName("an amount that does not divide evenly is marked as approximate; one person carries it alone")
        void detail_sharingLine() {
            ExpenseResponse uneven = expense("計程車", "1000", LocalDate.of(2026, 4, 10), 1);
            assertThat(helper.detail(trip, uneven, null, ming, true, true, BASE).sharing()).isEqualTo("3 人均分，每人約 ¥333");

            ExpenseResponse alone = expense("伴手禮", "2000", LocalDate.of(2026, 4, 10), 1);
            alone.setSplits(List.of(share(mika, "美香", "2000")));
            assertThat(helper.detail(trip, alone, null, ming, true, true, BASE).sharing()).isEqualTo("一個人負擔");

            ExpenseResponse byAmount = expense("藥妝", "8000", LocalDate.of(2026, 4, 10), 1);
            byAmount.setSplitType(SplitType.CUSTOM);
            assertThat(helper.detail(trip, byAmount, null, ming, true, true, BASE).sharing()).isEqualTo("各自金額");
        }

        @Test
        @DisplayName("an expense in another currency says it will be converted when settling")
        void detail_foreign() {
            ExpenseResponse tea = expense("珍珠奶茶", "120", LocalDate.of(2026, 4, 10), 1);
            tea.setCurrency("TWD");

            ExpenseViewHelper.Detail detail = helper.detail(trip, tea, null, ming, true, true, BASE);

            assertThat(detail.amount()).isEqualTo("NT$120");
            assertThat(detail.foreign()).isEqualTo("結算時會換算成 JPY。");
        }

        @Test
        @DisplayName("an expense recorded at a stop names the stop and leads to it")
        void detail_stop() {
            ExpenseResponse ticket = expense("門票", "3100", LocalDate.of(2026, 4, 10), 1);
            UUID stop = UUID.randomUUID();
            ticket.setActivityId(stop);

            ExpenseViewHelper.Detail detail = helper.detail(trip, ticket, "晴空塔", ming, true, true, BASE);

            assertThat(detail.stopName()).isEqualTo("晴空塔");
            assertThat(detail.stopHref()).isEqualTo(BASE + "/activities/" + stop);
            // the stop is gone: no name, so no link either
            assertThat(helper.detail(trip, ticket, null, ming, true, true, BASE).stopHref()).isNull();
        }

        @Test
        @DisplayName("only the person who recorded it and the trip's owner may delete it, and never a viewer")
        void detail_canDelete() {
            ExpenseResponse ramen = expense("一蘭拉麵", "4500", LocalDate.of(2026, 4, 10), 1);
            ramen.setCreatedBy(mika);

            assertThat(helper.detail(trip, ramen, null, mika, true, false, BASE).canDelete()).as("recorded it").isTrue();
            assertThat(helper.detail(trip, ramen, null, ming, true, true, BASE).canDelete()).as("owner").isTrue();
            assertThat(helper.detail(trip, ramen, null, ming, true, false, BASE).canDelete()).as("another editor").isFalse();
            assertThat(helper.detail(trip, ramen, null, mika, false, false, BASE).canDelete()).as("viewer").isFalse();
            assertThat(helper.detail(trip, ramen, null, null, true, false, BASE).canDelete()).as("nobody").isFalse();
        }

        @Test
        @DisplayName("without splits, a date or a note, nothing is made up; a share of someone who left has a name")
        void detail_sparse() {
            ExpenseResponse bare = expense("雜支", "500", null, 1);
            bare.setSplits(null);
            bare.setNote("  ");
            bare.setCategory(null);

            ExpenseViewHelper.Detail detail = helper.detail(trip, bare, null, ming, true, true, BASE);

            assertThat(detail.shares()).isEmpty();
            assertThat(detail.sharing()).isEqualTo("均分");
            assertThat(detail.date()).isNull();
            assertThat(detail.note()).isNull();
            assertThat(detail.category()).isEqualTo("其他");

            ExpenseResponse left = expense("晚餐", "3000", null, 1);
            left.setSplits(List.of(ExpenseSplitResponse.builder().userId(UUID.randomUUID()).amount(new BigDecimal("3000")).build()));
            assertThat(helper.detail(trip, left, null, ming, true, true, BASE).shares().get(0).name()).isEqualTo("已離開的成員");
        }
    }

    @Nested
    @DisplayName("form")
    class FormTests {

        @Test
        @DisplayName("a new expense: the viewer paid, everyone shares, the part about sharing stays folded")
        void form_blank() {
            ExpenseForm form = ExpenseForm.blank("JPY", TODAY, mika, helper.peopleOf(trip));

            ExpenseViewHelper.FormView view = helper.form(trip, form);

            assertThat(view.people()).extracting(ExpenseViewHelper.Person::name).containsExactly("小明", "美香", "大輝");
            assertThat(view.people()).extracting(ExpenseViewHelper.Person::payer).containsExactly(false, true, false);
            assertThat(view.people()).extracting(ExpenseViewHelper.Person::included).containsOnly(true);
            assertThat(view.people()).extracting(ExpenseViewHelper.Person::ghost).containsExactly(false, false, true);
            assertThat(view.people()).extracting(ExpenseViewHelper.Person::tone).containsExactly(0, 1, 2);
            assertThat(view.amount()).isNull();
            assertThat(view.sharing()).isEqualTo("全員均分");
            assertThat(view.open()).isFalse();
        }

        @Test
        @DisplayName("the currencies start with the trip's own, each once; the form's own is among them")
        void form_currencies() {
            ExpenseForm form = ExpenseForm.blank("JPY", TODAY, ming, helper.peopleOf(trip));
            assertThat(helper.form(trip, form).currencies())
                    .startsWith("JPY", "TWD").doesNotHaveDuplicates().contains("USD", "EUR", "KRW");

            form.setCurrency("CHF");
            assertThat(helper.form(trip, form).currencies()).endsWith("CHF");

            form.setCurrency("<script>");
            assertThat(helper.form(trip, form).currencies()).doesNotContain("<script>");
        }

        @Test
        @DisplayName("some of the people, nobody, by percentage, by amount: named, and unfolded")
        void form_sharingWord() {
            ExpenseForm form = ExpenseForm.blank("JPY", TODAY, ming, List.of(ming, mika));
            assertThat(helper.form(trip, form).sharing()).isEqualTo("2 人均分");
            assertThat(helper.form(trip, form).open()).isTrue();

            form.setParticipantIds(new ArrayList<>());
            assertThat(helper.form(trip, form).sharing()).isEqualTo("還沒選人");

            form.setSplitMethod("PERCENTAGE");
            form.getPercentages().put(ming.toString(), "60");
            form.getPercentages().put(mika.toString(), "40");
            ExpenseViewHelper.FormView percent = helper.form(trip, form);
            assertThat(percent.sharing()).isEqualTo("依百分比");
            assertThat(percent.open()).isTrue();
            assertThat(percent.people()).extracting(ExpenseViewHelper.Person::percent).containsExactly("60", "40", null);

            form.setSplitMethod("CUSTOM");
            form.getCustomAmounts().put(daiki.toString(), "1500");
            ExpenseViewHelper.FormView custom = helper.form(trip, form);
            assertThat(custom.sharing()).isEqualTo("各自金額");
            assertThat(custom.people()).extracting(ExpenseViewHelper.Person::share).containsExactly(null, null, "1500");
        }

        @Test
        @DisplayName("the amount is written as plain digits, without trailing zeros")
        void form_amount() {
            ExpenseForm form = ExpenseForm.blank("JPY", TODAY, ming, helper.peopleOf(trip));
            form.setAmount(new BigDecimal("4500.00"));
            assertThat(helper.form(trip, form).amount()).isEqualTo("4500");

            form.setAmount(new BigDecimal("12.50"));
            assertThat(helper.form(trip, form).amount()).isEqualTo("12.5");
        }

        @Test
        @DisplayName("a member without a name is still someone to choose")
        void form_namelessMember() {
            trip.setMembers(List.of(member(ming, null, Role.OWNER, false)));

            assertThat(helper.form(trip, ExpenseForm.blank("JPY", TODAY, ming, List.of(ming))).people().get(0).name())
                    .isEqualTo("成員");
        }

        @Test
        @DisplayName("peopleOf: everyone on the trip, ghosts included, in the trip's order")
        void peopleOf() {
            assertThat(helper.peopleOf(trip)).containsExactly(ming, mika, daiki);

            trip.setMembers(null);
            assertThat(helper.peopleOf(trip)).isEmpty();
        }
    }
}
