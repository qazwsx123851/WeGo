package com.wego.service;

import com.wego.dto.response.PaymentResponse;
import com.wego.dto.response.SettlementResponse;
import com.wego.dto.response.TripResponse;
import com.wego.util.MoneyFormat;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;

/**
 * What the settling page shows: who still pays whom, and the payments that were recorded.
 *
 * @contract
 *   - invariant: pure — no repository, no clock
 *   - calledBy: SettlementWebController, DemoSettlementController
 */
@Component
public class SettlementViewHelper {

    /** Nothing was recorded yet. */
    public static final String STATE_NONE = "none";
    /** Payments are still to be made. */
    public static final String STATE_OPEN = "open";
    /** Everything that was owed has been marked as paid. */
    public static final String STATE_DONE = "done";
    /** There are expenses, and nobody owes anybody (and nothing was ever marked as paid). */
    public static final String STATE_EVEN = "even";

    private static final String SOMEONE = "已離開的成員";

    /**
     * One payment: who pays whom, how much.
     *
     * @param fromId the person paying
     * @param toId the person being paid
     * @param from the name of the person paying
     * @param fromTone their avatar colour
     * @param to the name of the person being paid
     * @param toTone their avatar colour
     * @param amount 「¥12,400」
     * @param note what this payment is to the viewer (「你要付」「你會收到」), or null
     * @param paid true when it was marked as paid
     * @param rawAmount the amount as the form sends it back (「12400.00」): marking a payment
     *                  records exactly what the card shows; null for a recorded payment
     * @param paymentId the record, for taking it back; null for a payment still to be made
     */
    public record Transfer(UUID fromId, UUID toId, String from, int fromTone, String to, int toTone,
                           String amount, String note, boolean paid, String rawAmount, UUID paymentId) {}

    /**
     * The page.
     *
     * @param state one of the STATE_ constants
     * @param heading where the trip stands: 「還有 2 筆要付」「全部結清」
     * @param detail one sentence more
     * @param total everything spent, in the trip's currency
     * @param perPerson the total divided by the people
     * @param people how many people the trip has
     * @param open the payments still to be made
     * @param paid the payments that were recorded, the latest first
     * @param warning what to know about the figures, or null
     */
    public record Board(String state, String heading, String detail, String total, String perPerson, int people,
                        List<Transfer> open, List<Transfer> paid, String warning) {}

    /**
     * Builds the page.
     *
     * @contract
     *   - post: open payments are in the order the settlement has them; payments that are
     *           paid in the order they are handed in
     *   - post: each person has the avatar colour they have everywhere on the trip
     *   - post: a payment the viewer makes or receives says so
     *
     * @param trip the trip
     * @param settlement who still owes whom, and the totals; may be null (nothing recorded)
     * @param paid the payments that were recorded; may be null
     * @param viewer the person looking, may be null
     * @return the page
     */
    public Board board(TripResponse trip, SettlementResponse settlement, List<PaymentResponse> paid, UUID viewer) {
        String base = trip.getBaseCurrency();
        int digits = MoneyFormat.fractionDigits(base);
        List<TripResponse.MemberSummary> members = trip.getMembers();
        int people = members != null && !members.isEmpty() ? members.size() : 1;

        List<Transfer> open = settlement == null || settlement.getSettlements() == null ? List.of()
                : settlement.getSettlements().stream().map(item -> open(item, members, viewer, base)).toList();
        List<Transfer> done = paid == null ? List.of()
                : paid.stream().map(payment -> recorded(payment, members, viewer, base)).toList();
        boolean any = settlement != null && settlement.getExpenseCount() > 0;
        BigDecimal total = settlement != null && settlement.getTotalExpenses() != null
                ? settlement.getTotalExpenses() : BigDecimal.ZERO;
        boolean warned = settlement != null && settlement.getConversionWarnings() != null
                && !settlement.getConversionWarnings().isEmpty();

        String state;
        String heading;
        String detail;
        if (!open.isEmpty()) {
            state = STATE_OPEN;
            heading = "還有 %d 筆要付".formatted(open.size());
            detail = open.size() == 1
                    ? "付完這一筆，這趟的帳就結清了。"
                    : "照下面這樣付，%d 次就能把這趟的帳結清。".formatted(open.size());
        } else if (!any) {
            state = STATE_NONE;
            heading = "還沒有帳要結";
            detail = "記了花費之後，這裡會算出誰該付給誰。";
        } else if (!done.isEmpty()) {
            state = STATE_DONE;
            heading = "全部結清";
            detail = "這趟的帳都付清了。";
        } else {
            state = STATE_EVEN;
            heading = "沒有人欠誰";
            detail = "每個人先付的，剛好等於自己該出的。";
        }

        return new Board(state, heading, detail,
                MoneyFormat.format(total, base),
                MoneyFormat.format(total.divide(BigDecimal.valueOf(people), digits, RoundingMode.HALF_UP), base),
                people, open, done,
                warned ? "有外幣現在查不到匯率，金額先照原本的數字算，可能不準。" : null);
    }

    private static Transfer open(SettlementResponse.SettlementItemResponse item,
                                 List<TripResponse.MemberSummary> members, UUID viewer, String base) {
        String note = null;
        if (viewer != null && viewer.equals(item.getFromUserId())) {
            note = "你要付";
        } else if (viewer != null && viewer.equals(item.getToUserId())) {
            note = "你會收到";
        }
        return new Transfer(item.getFromUserId(), item.getToUserId(),
                named(item.getFromUserName()), TodoViewHelper.toneOf(item.getFromUserId(), members),
                named(item.getToUserName()), TodoViewHelper.toneOf(item.getToUserId(), members),
                MoneyFormat.format(item.getAmount(), base), note, false,
                item.getAmount() != null ? item.getAmount().toPlainString() : null, null);
    }

    private static Transfer recorded(PaymentResponse payment, List<TripResponse.MemberSummary> members,
                                     UUID viewer, String base) {
        String note = null;
        if (viewer != null && viewer.equals(payment.getFromUserId())) {
            note = "你付了";
        } else if (viewer != null && viewer.equals(payment.getToUserId())) {
            note = "你收到了";
        }
        // In the currency it was recorded in: the trip's, unless the trip changed currency since
        String currency = payment.getCurrency() != null ? payment.getCurrency() : base;
        return new Transfer(payment.getFromUserId(), payment.getToUserId(),
                named(payment.getFromUserName()), TodoViewHelper.toneOf(payment.getFromUserId(), members),
                named(payment.getToUserName()), TodoViewHelper.toneOf(payment.getToUserId(), members),
                MoneyFormat.format(payment.getAmount(), currency), note, true, null, payment.getId());
    }

    private static String named(String name) {
        return name == null || name.isBlank() ? SOMEONE : name;
    }
}
