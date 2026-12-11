package com.felipevelasque.wallet.idempotency.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;

@Embeddable
public record IdempotencyRecordId(
        @Column(name = "user_id", nullable = false) UUID userId,
        @Column(name = "idempotency_key", nullable = false) String key) implements Serializable {
}
