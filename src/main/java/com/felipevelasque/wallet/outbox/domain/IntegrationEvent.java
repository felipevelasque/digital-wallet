package com.felipevelasque.wallet.outbox.domain;

import java.util.UUID;

/**
 * An event other services may consume: a public, versioned contract (ADR 31). Implementations are
 * records; only their components go into the payload, not these methods.
 */
public interface IntegrationEvent {

    String eventType();

    String topic();

    String aggregateType();

    /** Kafka key: events of one aggregate land in one partition and keep their order. */
    UUID aggregateId();
}
