package com.wego.service;

import com.wego.dto.response.PaymentResponse;
import com.wego.dto.response.SettlementResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the settling page shows.
 */
class SettlementViewHelperTest {

    private final SettlementViewHelper helper = new SettlementViewHelper();

    private final UUID ming = UUID.randomUUID();
    private final UUID mika = UUID.randomUUID();
    private final UUID daiki = UUID.randomUUID();
    private final TripResponse trip = TripResponse.builder()
            .id(UUID.randomUUID()).baseCurrency("JPY")
            .members(List.of(
                    TripResponse.MemberSummary.builder().userId(ming).nickname("小明").role(Role.OWNER).build(),
                    TripResponse.MemberSummary.builder().userId(mika).nickname("美香").role(Role.EDITOR).build(),
                    TripResponse.MemberSummary.builder().userId(daiki).nickname("大輝").role(Role.VIEWER).isGhost(true).build()))
            .build();

    private final UUID record = UUID.randomUUID();

    private SettlementResponse.SettlementItemResponse pays(UUID from, String fromName, UUID to, String toName, String amount) {
        return SettlementResponse.SettlementItemResponse.builder()
                .fromUserId(from).fromUserName(fromName).toUserId(to).toUserName(toName).amount(new BigDecimal(amount)).build();
    }

    private PaymentResponse paid(UUID id, UUID from, String fromName, UUID to, String toName, String amount) {
        return PaymentResponse.builder().id(id)
                .fromUserId(from).fromUserName(fromName).toUserId(to).toUserName(toName)
                .amount(new BigDecimal(amount)).currency("JPY").build();
    }

    private SettlementResponse settlement(int expenses, String total, SettlementResponse.SettlementItemResponse... open) {
        return SettlementResponse.builder().settlements(List.of(open)).totalExpenses(new BigDecimal(total))
                .baseCurrency("JPY").expenseCount(expenses).build();
    }

    @Test
    @DisplayName("payments still to be made: how many, each with names, colours and amount; the viewer's say so")
    void board_open() {
        SettlementViewHelper.Board board = helper.board(trip,
                settlement(5, "173200", pays(mika, "美香", ming, "小明", "32000.4"), pays(daiki, "大輝", mika, "美香", "8150")),
                List.of(), ming);

        assertThat(board.state()).isEqualTo(SettlementViewHelper.STATE_OPEN);
        assertThat(board.heading()).isEqualTo("還有 2 筆要付");
        assertThat(board.detail()).isEqualTo("照下面這樣付，2 次就能把這趟的帳結清。");
        assertThat(board.total()).isEqualTo("¥173,200");
        assertThat(board.perPerson()).isEqualTo("¥57,733");
        assertThat(board.people()).isEqualTo(3);
        assertThat(board.open()).hasSize(2);
        SettlementViewHelper.Transfer first = board.open().get(0);
        assertThat(first.from()).isEqualTo("美香");
        assertThat(first.fromTone()).isEqualTo(1);
        assertThat(first.to()).isEqualTo("小明");
        assertThat(first.toTone()).isZero();
        assertThat(first.amount()).isEqualTo("¥32,000");
        assertThat(first.note()).isEqualTo("你會收到");
        assertThat(first.paid()).isFalse();
        assertThat(first.fromId()).isEqualTo(mika);
        assertThat(first.toId()).isEqualTo(ming);
        // What the form sends back is the amount to the cent, not what is printed
        assertThat(first.rawAmount()).isEqualTo("32000.4");
        assertThat(first.paymentId()).isNull();
        assertThat(board.open().get(1).note()).isNull();
        assertThat(board.paid()).isEmpty();
        assertThat(board.warning()).isNull();
    }

    @Test
    @DisplayName("one payment left says that this is the last one; the one who pays is told so")
    void board_lastOne() {
        SettlementViewHelper.Board board = helper.board(trip,
                settlement(2, "9000", pays(mika, "美香", ming, "小明", "3000")),
                List.of(paid(record, daiki, "大輝", ming, "小明", "3000")), mika);

        assertThat(board.heading()).isEqualTo("還有 1 筆要付");
        assertThat(board.detail()).isEqualTo("付完這一筆，這趟的帳就結清了。");
        assertThat(board.open().get(0).note()).isEqualTo("你要付");
        assertThat(board.paid()).hasSize(1);
        assertThat(board.paid().get(0).paid()).isTrue();
        assertThat(board.paid().get(0).note()).isNull();
        assertThat(board.paid().get(0).amount()).isEqualTo("¥3,000");
        // A recorded payment is taken back by its record
        assertThat(board.paid().get(0).paymentId()).isEqualTo(record);
        assertThat(board.paid().get(0).rawAmount()).isNull();
    }

    @Test
    @DisplayName("everything marked as paid: settled; what the viewer paid or received says so")
    void board_done() {
        SettlementViewHelper.Board board = helper.board(trip, settlement(2, "9000"),
                List.of(paid(record, mika, "美香", ming, "小明", "3000"), paid(UUID.randomUUID(), ming, "小明", daiki, "大輝", "500")), ming);

        assertThat(board.state()).isEqualTo(SettlementViewHelper.STATE_DONE);
        assertThat(board.heading()).isEqualTo("全部結清");
        assertThat(board.open()).isEmpty();
        assertThat(board.paid()).extracting(SettlementViewHelper.Transfer::note).containsExactly("你收到了", "你付了");
    }

    @Test
    @DisplayName("a payment recorded before the trip changed currency keeps the currency it was made in")
    void board_paidInItsOwnCurrency() {
        PaymentResponse old = paid(record, mika, "美香", ming, "小明", "1200.5");
        old.setCurrency("TWD");

        SettlementViewHelper.Board board = helper.board(trip, settlement(2, "9000"), List.of(old), null);

        assertThat(board.paid().get(0).amount()).isEqualTo("NT$1,201");
    }

    @Test
    @DisplayName("expenses, and nobody owes anybody")
    void board_even() {
        SettlementViewHelper.Board board = helper.board(trip, settlement(3, "9000"), List.of(), ming);

        assertThat(board.state()).isEqualTo(SettlementViewHelper.STATE_EVEN);
        assertThat(board.heading()).isEqualTo("沒有人欠誰");
    }

    @Test
    @DisplayName("nothing recorded, or figures that could not be worked out: nothing to settle")
    void board_none() {
        SettlementViewHelper.Board empty = helper.board(trip, settlement(0, "0"), null, ming);
        SettlementViewHelper.Board missing = helper.board(trip, null, null, null);

        assertThat(empty.state()).isEqualTo(SettlementViewHelper.STATE_NONE);
        assertThat(empty.heading()).isEqualTo("還沒有帳要結");
        assertThat(empty.total()).isEqualTo("¥0");
        assertThat(missing.state()).isEqualTo(SettlementViewHelper.STATE_NONE);
        assertThat(missing.open()).isEmpty();
        assertThat(missing.paid()).isEmpty();
    }

    @Test
    @DisplayName("a rate that could not be looked up is said in one sentence; someone without a name is 已離開的成員")
    void board_warningAndNames() {
        SettlementResponse settlement = settlement(1, "100", pays(UUID.randomUUID(), " ", ming, null, "100"));
        settlement.setConversionWarnings(List.of("USD → JPY 匯率服務不可用，使用原始金額"));

        SettlementViewHelper.Board board = helper.board(trip, settlement, List.of(), ming);

        assertThat(board.warning()).isEqualTo("有外幣現在查不到匯率，金額先照原本的數字算，可能不準。");
        assertThat(board.open().get(0).from()).isEqualTo("已離開的成員");
        assertThat(board.open().get(0).to()).isEqualTo("已離開的成員");
        assertThat(board.open().get(0).fromTone()).isZero();
    }
}
