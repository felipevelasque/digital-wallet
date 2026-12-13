-- Notifications created by the Kafka consumer (ADR 32). Simulated: stored, not sent.
CREATE TABLE notifications (
    id         UUID         NOT NULL,
    account_id UUID         NOT NULL,
    event_id   UUID         NOT NULL,                  -- the outbox event that caused it
    type       VARCHAR(50)  NOT NULL,
    message    VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL,

    CONSTRAINT pk_notifications         PRIMARY KEY (id),
    CONSTRAINT fk_notifications_account FOREIGN KEY (account_id) REFERENCES accounts (id)
);

CREATE INDEX idx_notifications_account ON notifications (account_id, created_at);

-- Idempotent consumer: Kafka delivers at least once, so each consumer records the events it has
-- handled, in the same transaction as its work, and skips a redelivered one.
CREATE TABLE processed_events (
    consumer     VARCHAR(100) NOT NULL,
    event_id     UUID         NOT NULL,
    processed_at TIMESTAMPTZ  NOT NULL,

    CONSTRAINT pk_processed_events PRIMARY KEY (consumer, event_id)
);
