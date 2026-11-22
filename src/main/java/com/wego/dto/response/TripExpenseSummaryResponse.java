package com.wego.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Where one trip's shared expenses stand for one of its members.
 *
 * @contract
 *   - invariant: tripId is never null
 *   - invariant: totalExpenses and userBalance are in baseCurrency
 *   - invariant: userBalance is positive when the others owe the member, negative when the
 *                member owes the others, zero when neither; the same figure as on the
 *                trip's own expense page
 *   - calledBy: GlobalExpenseService#getTripSummaries
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TripExpenseSummaryResponse {

    private UUID tripId;
    private String tripTitle;
    private LocalDate startDate;
    private String baseCurrency;
    private BigDecimal totalExpenses;
    private int expenseCount;
    private BigDecimal userBalance;
}
