package com.felipevelasque.wallet.notification.domain;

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

/** Simulated: stored instead of sent as a push or e-mail (ADR 32). */
@Entity
@Table(name = "notifications")
public class Notification {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "account_id", nullable = false, updatable = false)
    private UUID accountId;

    @Column(name = "event_id", nullable = false, updatable = false)
    private UUID eventId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 50)
    private NotificationType type;

    @Column(nullable = false, updatable = false)
    private String message;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Notification() {
    }

    private Notification(UUID accountId, UUID eventId, NotificationType type, String message, Instant createdAt) {
        this.accountId = Objects.requireNonNull(accountId, "accountId");
        this.eventId = Objects.requireNonNull(eventId, "eventId");
        this.type = type;
        this.message = message;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    }

    /** For the payee: money came in. */
    public static Notification transferReceived(UUID payeeAccountId, UUID eventId, BigDecimal amount, Instant now) {
        return new Notification(payeeAccountId, eventId, NotificationType.TRANSFER_RECEIVED,
                "You received R$ " + amount.toPlainString() + ".", now);
    }

    /** For the payer: the payee sent the money back. */
    public static Notification transferReversed(UUID payerAccountId, UUID eventId, BigDecimal amount, Instant now) {
        return new Notification(payerAccountId, eventId, NotificationType.TRANSFER_REVERSED,
                "A transfer of R$ " + amount.toPlainString() + " was reversed and returned to you.", now);
    }

    public UUID getId() {
        return id;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public UUID getEventId() {
        return eventId;
    }

    public NotificationType getType() {
        return type;
    }

    public String getMessage() {
        return message;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
