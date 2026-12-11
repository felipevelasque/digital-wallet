package com.felipevelasque.wallet.idempotency.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A used idempotency key. Rows are created by an {@code INSERT ... ON CONFLICT DO NOTHING}
 * (see {@code IdempotencyService}), never by {@code persist}, so creation needs no factory here.
 */
@Entity
@Table(name = "idempotency_keys")
public class IdempotencyRecord {

    @EmbeddedId
    private IdempotencyRecordId id;

    @Column(name = "request_hash", nullable = false, length = 64, updatable = false)
    private String requestHash;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_body")
    private String responseBody;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected IdempotencyRecord() {
    }

    public boolean isSameRequest(String requestHash) {
        return this.requestHash.equals(requestHash);
    }

    public void complete(String responseBody) {
        if (this.responseBody != null) {
            throw new IllegalStateException("Idempotency key already completed.");
        }
        this.responseBody = Objects.requireNonNull(responseBody, "responseBody");
    }

    public IdempotencyRecordId getId() {
        return id;
    }

    public String getResponseBody() {
        return responseBody;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
