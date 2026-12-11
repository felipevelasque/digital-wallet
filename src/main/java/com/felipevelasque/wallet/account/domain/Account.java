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
 * is the source of truth. Balance changes are added together with the ledger (step 6).
 *
 * <p>The owner is referenced by id ({@code userId}) instead of a JPA relationship: an account
 * never needs to load its user, and this avoids lazy-loading surprises.
 */
@Entity
@Table(name = "accounts")
public class Account {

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
