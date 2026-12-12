package com.felipevelasque.wallet.transfer.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * The business side of a transfer: who, how much and in which status. The money itself moves
 * only in the ledger; {@link #complete} records which ledger transaction did it (ADR 27).
 *
 * <p>The status changes only through the transition methods, which reject any move
 * {@link TransferStatus#canMoveTo} does not allow.
 */
@Entity
@Table(name = "transfers")
public class Transfer {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "payer_account_id", nullable = false, updatable = false)
    private UUID payerAccountId;

    @Column(name = "payee_account_id", nullable = false, updatable = false)
    private UUID payeeAccountId;

    @Column(nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal amount;

    @Column(updatable = false)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransferStatus status;

    @Column(name = "ledger_transaction_id")
    private UUID ledgerTransactionId;

    @Column(name = "failure_reason", length = 50)
    private String failureReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Required by JPA. Not for application code. */
    protected Transfer() {
    }

    private Transfer(UUID payerAccountId, UUID payeeAccountId, BigDecimal amount, String description,
            Instant createdAt) {
        Objects.requireNonNull(payerAccountId, "payerAccountId");
        Objects.requireNonNull(payeeAccountId, "payeeAccountId");
        Objects.requireNonNull(createdAt, "createdAt");
        if (payerAccountId.equals(payeeAccountId)) {
            throw new IllegalArgumentException("Payer and payee accounts must be different.");
        }
        this.payerAccountId = payerAccountId;
        this.payeeAccountId = payeeAccountId;
        this.amount = normalizeAmount(amount);
        this.description = normalizeDescription(description);
        this.status = TransferStatus.PENDING;
        this.createdAt = createdAt;
        this.updatedAt = createdAt;
    }

    public static Transfer request(UUID payerAccountId, UUID payeeAccountId, BigDecimal amount,
            String description, Instant now) {
        return new Transfer(payerAccountId, payeeAccountId, amount, description, now);
    }

    public void authorize(Instant now) {
        moveTo(TransferStatus.AUTHORIZED, now);
    }

    public void complete(UUID ledgerTransactionId, Instant now) {
        Objects.requireNonNull(ledgerTransactionId, "ledgerTransactionId");
        moveTo(TransferStatus.COMPLETED, now);
        this.ledgerTransactionId = ledgerTransactionId;
    }

    /** {@code reason} is a stable code (e.g. {@code AUTHORIZER_DENIED}), shown to the client. */
    public void fail(String reason, Instant now) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("A failure needs a reason.");
        }
        moveTo(TransferStatus.FAILED, now);
        this.failureReason = reason;
    }

    public boolean involves(UUID accountId) {
        return payerAccountId.equals(accountId) || payeeAccountId.equals(accountId);
    }

    private void moveTo(TransferStatus next, Instant now) {
        Objects.requireNonNull(now, "now");
        if (!status.canMoveTo(next)) {
            throw new InvalidTransferStatusException(status, next);
        }
        this.status = next;
        this.updatedAt = now;
    }

    /** Same rule as the ledger; repeated so a transfer is valid before it reaches the ledger. */
    private static BigDecimal normalizeAmount(BigDecimal amount) {
        Objects.requireNonNull(amount, "amount");
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Amount must be positive.");
        }
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Amount must have at most 2 decimal places.");
        }
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static String normalizeDescription(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }
        return description.strip();
    }

    public UUID getId() {
        return id;
    }

    public UUID getPayerAccountId() {
        return payerAccountId;
    }

    public UUID getPayeeAccountId() {
        return payeeAccountId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getDescription() {
        return description;
    }

    public TransferStatus getStatus() {
        return status;
    }

    public UUID getLedgerTransactionId() {
        return ledgerTransactionId;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
