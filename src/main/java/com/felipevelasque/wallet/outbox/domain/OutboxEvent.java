package com.felipevelasque.wallet.outbox.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "outbox_events")
public class OutboxEvent {

    /** Sent as the {@code event-id} header: consumers deduplicate by it (ADR 32). */
    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "aggregate_type", nullable = false, updatable = false, length = 50)
    private String aggregateType;

    @Column(name = "aggregate_id", nullable = false, updatable = false)
    private UUID aggregateId;

    @Column(name = "event_type", nullable = false, updatable = false, length = 100)
    private String eventType;

    @Column(nullable = false, updatable = false)
    private String topic;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, updatable = false)
    private String payload;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    /** Never part of the payload: it travels as a Kafka header (ADR 34). */
    @Column(name = "trace_parent", updatable = false, length = 100)
    private String traceParent;

    protected OutboxEvent() {
    }

    private OutboxEvent(IntegrationEvent event, String payload, String traceParent, Instant occurredAt) {
        this.aggregateType = Objects.requireNonNull(event.aggregateType(), "aggregateType");
        this.aggregateId = Objects.requireNonNull(event.aggregateId(), "aggregateId");
        this.eventType = Objects.requireNonNull(event.eventType(), "eventType");
        this.topic = Objects.requireNonNull(event.topic(), "topic");
        this.payload = Objects.requireNonNull(payload, "payload");
        this.occurredAt = Objects.requireNonNull(occurredAt, "occurredAt");
        this.traceParent = traceParent;
    }

    /** @param traceParent W3C traceparent of the current request, or {@code null} outside a trace */
    public static OutboxEvent of(IntegrationEvent event, String payload, String traceParent, Instant occurredAt) {
        return new OutboxEvent(event, payload, traceParent, occurredAt);
    }

    public void markPublished(Instant now) {
        if (publishedAt != null) {
            throw new IllegalStateException("Outbox event already published.");
        }
        this.publishedAt = Objects.requireNonNull(now, "now");
    }

    public boolean isPublished() {
        return publishedAt != null;
    }

    public UUID getId() {
        return id;
    }

    public String getAggregateType() {
        return aggregateType;
    }

    public UUID getAggregateId() {
        return aggregateId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getTopic() {
        return topic;
    }

    public String getPayload() {
        return payload;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public Optional<String> getTraceParent() {
        return Optional.ofNullable(traceParent);
    }
}
