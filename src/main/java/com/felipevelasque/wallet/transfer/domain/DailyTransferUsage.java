package com.felipevelasque.wallet.transfer.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * How much one account sent on one day. No factory: rows are created by an
 * {@code INSERT ... ON CONFLICT DO NOTHING} and changed only under a row lock (ADR 29).
 */
@Entity
@Table(name = "daily_transfer_usage")
public class DailyTransferUsage {

    @EmbeddedId
    private DailyTransferUsageId id;

    @Column(name = "amount_used", nullable = false, precision = 19, scale = 2)
    private BigDecimal amountUsed = BigDecimal.ZERO.setScale(2);

    protected DailyTransferUsage() {
    }

    public void consume(BigDecimal amount, BigDecimal limit) {
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(limit, "limit");
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Amount must be positive.");
        }
        BigDecimal after = amountUsed.add(amount);
        if (after.compareTo(limit) > 0) {
            throw new DailyLimitExceededException(remaining(limit));
        }
        this.amountUsed = after;
    }

    /** Never negative, even if the limit was lowered after the money was sent. */
    public BigDecimal remaining(BigDecimal limit) {
        return limit.subtract(amountUsed).max(BigDecimal.ZERO);
    }

    public DailyTransferUsageId getId() {
        return id;
    }

    public BigDecimal getAmountUsed() {
        return amountUsed;
    }
}
