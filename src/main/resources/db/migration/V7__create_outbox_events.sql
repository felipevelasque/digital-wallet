-- Transactional outbox (ADR 31): an event is inserted in the same database transaction as the
-- change it describes, so it exists if and only if that change commits. A relay publishes it to
-- Kafka afterwards and fills published_at.
CREATE TABLE outbox_events (
    id             UUID         NOT NULL,
    aggregate_type VARCHAR(50)  NOT NULL,
    aggregate_id   UUID         NOT NULL,              -- also the Kafka key: one aggregate, one partition, in order
    event_type     VARCHAR(100) NOT NULL,              -- versioned, e.g. transfer.completed.v1
    topic          VARCHAR(255) NOT NULL,
    payload        JSONB        NOT NULL,
    occurred_at    TIMESTAMPTZ  NOT NULL,
    published_at   TIMESTAMPTZ,                        -- NULL while pending

    CONSTRAINT pk_outbox_events PRIMARY KEY (id)
);

-- The relay reads only pending events, oldest first; published ones stay out of this index.
CREATE INDEX idx_outbox_events_pending ON outbox_events (occurred_at, id) WHERE published_at IS NULL;
