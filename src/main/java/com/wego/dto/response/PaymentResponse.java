package com.wego.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A payment that was marked as paid, with the names of the two people.
 *
 * @contract
 *   - invariant: amount is in `currency`, the trip's currency when it was recorded
 *   - calledBy: SettlementService#getPayments
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentResponse {

    private UUID id;
    private UUID fromUserId;
    private String fromUserName;
    private boolean fromIsGhost;
    private UUID toUserId;
    private String toUserName;
    private boolean toIsGhost;
    private BigDecimal amount;
    private String currency;
    private Instant paidAt;
}
