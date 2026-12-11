package com.felipevelasque.wallet.account.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * A wallet account. {@code balance} is the materialized balance (see ADR 5); the ledger
 * is the source of truth. The balance only changes through {@link #credit} and {@link #debit},
 * called by the {@code LedgerService} in the same database transaction as the ledger entries.
 *
 * <p>The owner is referenced by id ({@code userId}) instead of a JPA relationship: an account
 * never needs to load its user, and this avoids lazy-loading surprises.
 */
@Entity
@Table(name = "accounts")
public class Account {

    /** The SYSTEM account created by migration V1: money entering the wallet comes from here. */
    public static final UUID SYSTEM_ACCOUNT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "user_id", unique = true)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AccountType type;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Required by JPA. Not for application code. */
    protected Account() {
    }

    private Account(UUID userId) {
        this.userId = userId;
        this.type = AccountType.USER;
        this.balance = BigDecimal.ZERO.setScale(2);
        this.createdAt = Instant.now();
    }

    /** Every new user account starts empty. Money only enters through the ledger. */
    public static Account openFor(UUID userId) {
        return new Account(Objects.requireNonNull(userId, "userId"));
    }

    /** Money in. The caller must hold a lock on this account (see {@code LedgerService}). */
    public void credit(BigDecimal amount) {
        requirePositive(amount);
        this.balance = this.balance.add(amount);
    }

    /**
     * Money out. A USER account can never go negative: the domain refuses it here with a clear
     * error, and the CHECK constraint in the database is the last line of defense (ADR 7).
     * The caller must hold a lock on this account (see {@code LedgerService}).
     */
    public void debit(BigDecimal amount) {
        requirePositive(amount);
        if (type == AccountType.USER && balance.compareTo(amount) < 0) {
            throw new InsufficientBalanceException();
        }
        this.balance = this.balance.subtract(amount);
    }

    private static void requirePositive(BigDecimal amount) {
        Objects.requireNonNull(amount, "amount");
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Amount must be positive.");
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public AccountType getType() {
        return type;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
