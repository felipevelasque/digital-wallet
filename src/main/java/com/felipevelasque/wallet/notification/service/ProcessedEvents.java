package com.felipevelasque.wallet.notification.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Same claim as idempotency keys (ADR 20): the insert wins once per (consumer, event). A concurrent
 * redelivery waits on the primary key until the first one commits, then gets 0.
 */
@Component
class ProcessedEvents {

    private final JdbcClient jdbc;

    ProcessedEvents(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** @return {@code true} the first time, {@code false} for a redelivered event */
    boolean claim(String consumer, UUID eventId, Instant now) {
        return jdbc.sql("""
                        insert into processed_events (consumer, event_id, processed_at)
                        values (:consumer, :eventId, :now)
                        on conflict do nothing""")
                .param("consumer", consumer)
                .param("eventId", eventId)
                .param("now", Timestamp.from(now))
                .update() == 1;
    }
}
