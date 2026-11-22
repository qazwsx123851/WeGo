package com.wego.service;

import com.wego.dto.response.TripExpenseSummaryResponse;
import com.wego.util.MoneyFormat;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the expense page across trips shows (templates/expense/global-overview.html): what
 * the reader can get back and has to pay, and each trip with its own figure.
 *
 * Trips can keep their accounts in different currencies, and the page does not convert
 * between them: a total is one line per currency.
 *
 * @contract
 *   - calledBy: GlobalExpenseController
 */
@Component
public class GlobalExpenseViewHelper {

    /** The reader gets money back. */
    public static final String TO_GET = "可以收回";
    /** The reader owes money. */
    public static final String TO_PAY = "還要付";

    /**
     * One figure of the summary.
     *
     * @param label 「可以收回」 or 「還要付」
     * @param amount 「NT$3,200」
     * @param tone pos (to get back) or neg (to pay)
     */
    public record Figure(String label, String amount, String tone) {}

    /**
     * One trip.
     *
     * @param tripId the trip
     * @param href the trip's expense page
     * @param title the trip's name
     * @param sub 「花了 NT$48,000　12 筆」
     * @param label 「可以收回」「還要付」; null when the reader neither gets nor pays
     * @param amount the reader's figure without its sign: 「NT$3,200」; null with a null label
     * @param tone pos, neg or null
     */
    public record Row(UUID tripId, String href, String title, String sub, String label, String amount, String tone) {}

    /**
     * The trips of one kind.
     *
     * @param key open (the reader still gets or pays something) or even
     * @param title 「還沒結清」「沒有要收或要付的」
     * @param rows the trips, in the order they were given
     */
    public record Group(String key, String title, List<Row> rows) {}

    /**
     * The page.
     *
     * @param figures what the reader gets back and pays, a pair per currency; empty when
     *                there is nothing either way
     * @param groups the groups that have trips: open first
     * @param trips how many trips have shared expenses
     */
    public record Ledger(List<Figure> figures, List<Group> groups, int trips) {}

    /**
     * @contract
     *   - pre: summaries may be null (taken as none); each has tripId
     *   - post: a balance is rounded to the decimals of its currency before it is judged,
     *           so a trip that is off by less than the smallest coin counts as even
     *   - post: figures hold, currency by currency in the order first met, what to get
     *           back and then what to pay; a side that is zero is left out
     *
     * @param summaries the reader's trips with shared expenses, in the order to show them
     * @return the page
     */
    public Ledger ledger(List<TripExpenseSummaryResponse> summaries) {
        List<TripExpenseSummaryResponse> all = summaries != null ? summaries : List.of();
        Map<String, BigDecimal[]> sums = new LinkedHashMap<>();
        List<Row> open = new ArrayList<>();
        List<Row> even = new ArrayList<>();

        for (TripExpenseSummaryResponse trip : all) {
            String currency = trip.getBaseCurrency();
            BigDecimal balance = (trip.getUserBalance() != null ? trip.getUserBalance() : BigDecimal.ZERO)
                    .setScale(MoneyFormat.fractionDigits(currency), RoundingMode.HALF_UP);
            BigDecimal total = trip.getTotalExpenses() != null ? trip.getTotalExpenses() : BigDecimal.ZERO;
            String sub = "花了 " + MoneyFormat.format(total, currency) + "　" + trip.getExpenseCount() + " 筆";
            String href = "/trips/" + trip.getTripId() + "/expenses";

            if (balance.signum() == 0) {
                even.add(new Row(trip.getTripId(), href, trip.getTripTitle(), sub, null, null, null));
                continue;
            }
            boolean toGet = balance.signum() > 0;
            BigDecimal[] sum = sums.computeIfAbsent(currency != null ? currency : "",
                    key -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
            sum[toGet ? 0 : 1] = sum[toGet ? 0 : 1].add(balance.abs());
            open.add(new Row(trip.getTripId(), href, trip.getTripTitle(), sub, toGet ? TO_GET : TO_PAY,
                    MoneyFormat.format(balance.abs(), currency), toGet ? "pos" : "neg"));
        }

        List<Figure> figures = new ArrayList<>();
        sums.forEach((currency, sum) -> {
            String code = currency.isEmpty() ? null : currency;
            if (sum[0].signum() > 0) {
                figures.add(new Figure(TO_GET, MoneyFormat.format(sum[0], code), "pos"));
            }
            if (sum[1].signum() > 0) {
                figures.add(new Figure(TO_PAY, MoneyFormat.format(sum[1], code), "neg"));
            }
        });

        List<Group> groups = new ArrayList<>();
        if (!open.isEmpty()) {
            groups.add(new Group("open", "還沒結清", open));
        }
        if (!even.isEmpty()) {
            groups.add(new Group("even", "沒有要收或要付的", even));
        }
        return new Ledger(figures, groups, all.size());
    }
}
