package com.felipevelasque.wallet.outbox.service;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Component;

/**
 * The first signal that Kafka or the relay stopped: events pile up and the oldest one ages (ADR 35).
 * Read on each scrape through the partial index of pending events, so it stays cheap.
 */
@Component
class OutboxMetrics implements MeterBinder {

    static final String PENDING = "wallet.outbox.pending";
    static final String OLDEST_PENDING_AGE = "wallet.outbox.oldest.pending.age";

    private final OutboxEventRepository repository;
    private final Clock clock;

    OutboxMetrics(OutboxEventRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        Gauge.builder(PENDING, repository, OutboxEventRepository::countPending)
                .description("Outbox events not yet acknowledged by Kafka")
                .register(registry);
        Gauge.builder(OLDEST_PENDING_AGE, this, OutboxMetrics::oldestPendingAgeSeconds)
                .description("Age of the oldest pending outbox event, 0 when none")
                .baseUnit("seconds")
                .register(registry);
    }

    private double oldestPendingAgeSeconds() {
        return repository.oldestPendingOccurredAt()
                .map(oldest -> Duration.between(oldest, clock.instant()).toMillis() / 1000.0)
                .orElse(0.0);
    }
}
