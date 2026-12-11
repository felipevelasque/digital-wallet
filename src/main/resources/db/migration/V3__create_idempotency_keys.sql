-- Idempotency keys (ADR 20): a retried POST with the same key replays the stored response
-- instead of moving money again.
--
-- The row is inserted at the start of the operation and completed with the response at the end,
-- in the same database transaction. A concurrent request with the same key blocks on the primary
-- key until the first one commits (then replays) or rolls back (then runs).
CREATE TABLE idempotency_keys (
    user_id         UUID         NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    request_hash    VARCHAR(64)  NOT NULL,              -- SHA-256 (hex) of the operation and its request
    response_body   JSONB,                              -- NULL only inside the transaction that owns the key
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),

    -- Scoped per user: two users may pick the same key without affecting each other.
    CONSTRAINT pk_idempotency_keys      PRIMARY KEY (user_id, idempotency_key),
    CONSTRAINT fk_idempotency_keys_user FOREIGN KEY (user_id) REFERENCES users (id)
);
