package com.felipevelasque.wallet.ledger.domain;

import com.felipevelasque.wallet.account.domain.Account;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.UuidGenerator;

/**
 * The "header" of a money movement (a deposit or a transfer) and its two entries.
 *
 * <p>Double entry is guaranteed by construction: the only way to create a transaction is a
 * factory method, and the constructor always creates exactly one DEBIT on the source and one
 * CREDIT on the destination, with the same amount. Nobody can build a half transaction.
 */
@Entity
@Immutable
@Table(name = "ledger_transactions")
public class LedgerTransaction {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private LedgerTransactionType type;

    @Column(nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal amount;

    @Column(name = "source_account_id", nullable = false, updatable = false)
    private UUID sourceAccountId;

    @Column(name = "destination_account_id", nullable = false, updatable = false)
    private UUID destinationAccountId;

    @Column(updatable = false)
    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    // Saving the transaction also inserts its entries (cascade), in the same flush.
    @OneToMany(mappedBy = "transaction", cascade = CascadeType.PERSIST)
    private List<LedgerEntry> entries = new ArrayList<>();

    /** Required by JPA. Not for application code. */
    protected LedgerTransaction() {
    }

    private LedgerTransaction(LedgerTransactionType type, UUID sourceAccountId, UUID destinationAccountId,
            BigDecimal amount, String description, Instant createdAt) {
        Objects.requireNonNull(sourceAccountId, "sourceAccountId");
        Objects.requireNonNull(destinationAccountId, "destinationAccountId");
        Objects.requireNonNull(createdAt, "createdAt");
        if (sourceAccountId.equals(destinationAccountId)) {
            throw new IllegalArgumentException("Source and destination accounts must be different.");
        }
        this.type = type;
        this.amount = normalizeAmount(amount);
        this.sourceAccountId = sourceAccountId;
        this.destinationAccountId = destinationAccountId;
        this.description = normalizeDescription(description);
        this.createdAt = createdAt;
        this.entries.add(new LedgerEntry(this, sourceAccountId, EntryDirection.DEBIT, this.amount, createdAt));
        this.entries.add(new LedgerEntry(this, destinationAccountId, EntryDirection.CREDIT, this.amount, createdAt));
    }

    /** Money entering the wallet: debits the SYSTEM account and credits the user's account. */
    public static LedgerTransaction deposit(UUID destinationAccountId, BigDecimal amount, String description,
            Instant createdAt) {
        return new LedgerTransaction(LedgerTransactionType.DEPOSIT, Account.SYSTEM_ACCOUNT_ID, destinationAccountId,
                amount, description, createdAt);
    }

    /** Money moving between two users: debits the payer's account and credits the payee's. */
    public static LedgerTransaction transfer(UUID sourceAccountId, UUID destinationAccountId, BigDecimal amount,
            String description, Instant createdAt) {
        if (Account.SYSTEM_ACCOUNT_ID.equals(sourceAccountId) || Account.SYSTEM_ACCOUNT_ID.equals(destinationAccountId)) {
            throw new IllegalArgumentException("A transfer happens between user accounts only.");
        }
        return new LedgerTransaction(LedgerTransactionType.TRANSFER, sourceAccountId, destinationAccountId,
                amount, description, createdAt);
    }

    /** Whether the account is one of the two sides (used to decide who may see it). */
    public boolean involves(UUID accountId) {
        return sourceAccountId.equals(accountId) || destinationAccountId.equals(accountId);
    }

    /**
     * Positive, with at most 2 decimal places, stored with exactly 2 ({@code 10} becomes {@code 10.00}).
     * The API already validates this; repeating it here protects the ledger from any other caller.
     */
    private static BigDecimal normalizeAmount(BigDecimal amount) {
        Objects.requireNonNull(amount, "amount");
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Amount must be positive.");
        }
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Amount must have at most 2 decimal places.");
        }
        // UNNECESSARY: never round money silently; the check above guarantees it is exact.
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

    public LedgerTransactionType getType() {
        return type;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public UUID getSourceAccountId() {
        return sourceAccountId;
    }

    public UUID getDestinationAccountId() {
        return destinationAccountId;
    }

    public String getDescription() {
        return description;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public List<LedgerEntry> getEntries() {
        return List.copyOf(entries);
    }
}
