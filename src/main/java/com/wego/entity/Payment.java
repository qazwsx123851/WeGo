package com.wego.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Money one person of a trip handed to another, to settle what the trip's expenses left
 * between them.
 *
 * What is still owed is the expenses' shares less these records (SettlementService), so a
 * record is exactly what was on the page when it was marked as paid, and taking it back is
 * deleting it.
 *
 * @contract
 *   - invariant: tripId, payerId, payeeId, amount, currency, createdAt are never null
 *   - invariant: amount > 0, payerId != payeeId
 *   - invariant: currency is the trip's currency at the time it was recorded
 *   - invariant: payerId and payeeId are members of the trip, or placeholders of it
 *                (GhostMember), like Expense.paidBy
 *   - invariant: recordedBy is null for a record made from shares that were marked as
 *                settled before there were payment records (PaymentBackfill)
 *
 * @see com.wego.service.SettlementService
 */
@Entity
@Table(name = "payments", indexes = {
    @Index(name = "idx_payment_trip_id", columnList = "trip_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "trip_id", nullable = false)
    private UUID tripId;

    /** Who handed the money over. */
    @Column(name = "payer_id", nullable = false)
    private UUID payerId;

    /** Who received it. */
    @Column(name = "payee_id", nullable = false)
    private UUID payeeId;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    /** The member who marked it as paid; null for a record made by PaymentBackfill. */
    @Column(name = "recorded_by")
    private UUID recordedBy;

    @Column(name = "created_at", nullable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Payment payment = (Payment) o;
        return id != null && Objects.equals(id, payment.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }

    @Override
    public String toString() {
        return "Payment{id=" + id + ", tripId=" + tripId + ", payerId=" + payerId + ", payeeId=" + payeeId
                + ", amount=" + amount + ", currency='" + currency + "'}";
    }
}
