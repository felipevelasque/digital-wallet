package com.felipevelasque.wallet.outbox.service;

import com.felipevelasque.wallet.outbox.config.OutboxProperties;
import com.felipevelasque.wallet.outbox.domain.OutboxEvent;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.observation.transport.ReceiverContext;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Polling publisher (ADR 31). An event is marked published only after Kafka acknowledged it, so a
 * crash in between publishes it again: delivery is at least once, and consumers deduplicate by
 * {@link #EVENT_ID_HEADER} (ADR 32).
 */
@Component
public class OutboxRelay {

    public static final String EVENT_ID_HEADER = "event-id";
    public static final String EVENT_TYPE_HEADER = "event-type";

    static final String PUBLISH_OBSERVATION = "wallet.outbox.publish";

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxEventRepository repository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final TransactionTemplate transactionTemplate;
    private final ObservationRegistry observationRegistry;
    private final OutboxProperties properties;
    private final Clock clock;

    OutboxRelay(OutboxEventRepository repository, KafkaTemplate<String, String> kafkaTemplate,
            TransactionTemplate transactionTemplate, ObservationRegistry observationRegistry,
            OutboxProperties properties, Clock clock) {
        this.repository = repository;
        this.kafkaTemplate = kafkaTemplate;
        this.transactionTemplate = transactionTemplate;
        this.observationRegistry = observationRegistry;
        this.properties = properties;
        this.clock = clock;
    }

    /** A full batch means more may be waiting, so it keeps going instead of sleeping. */
    @Scheduled(fixedDelayString = "${app.outbox.relay.interval}")
    void relay() {
        try {
            int published;
            do {
                published = publishPending();
            } while (published == properties.batchSize());
        } catch (OutboxPublishException ex) {
            // Expected while Kafka is down: the events stay pending and the next run retries them.
            log.warn("Outbox relay could not publish, will retry: {}", ex.getMessage());
        }
    }

    /** @return how many events were published */
    public int publishPending() {
        Integer published = transactionTemplate.execute(status -> publishBatch());
        return published == null ? 0 : published;
    }

    private int publishBatch() {
        List<OutboxEvent> events = repository.lockPending(properties.batchSize());
        if (events.isEmpty()) {
            return 0;
        }
        // Sent together, awaited together; one producer keeps the order within each partition.
        CompletableFuture<?>[] sends = events.stream().map(this::send).toArray(CompletableFuture[]::new);
        awaitAcknowledgements(CompletableFuture.allOf(sends));

        Instant now = clock.instant();
        events.forEach(event -> event.markPublished(now));
        return events.size();
    }

    private CompletableFuture<?> send(OutboxEvent event) {
        ProducerRecord<String, String> record =
                new ProducerRecord<>(event.getTopic(), event.getAggregateId().toString(), event.getPayload());
        record.headers()
                .add(EVENT_ID_HEADER, event.getId().toString().getBytes(StandardCharsets.UTF_8))
                .add(EVENT_TYPE_HEADER, event.getEventType().getBytes(StandardCharsets.UTF_8));
        try {
            return event.getTraceParent()
                    .map(traceParent -> inOriginalTrace(traceParent, () -> kafkaTemplate.send(record)))
                    .orElseGet(() -> kafkaTemplate.send(record));
        } catch (RuntimeException ex) {
            // Thrown before any future exists, e.g. no metadata within max.block.ms: stop the batch.
            throw new OutboxPublishException(ex.toString(), ex);
        }
    }

    /**
     * The scheduled run has a trace of its own; a receiver-style observation takes its parent from the
     * saved traceparent instead, so the Kafka send and the consumer join the request's trace (ADR 34).
     */
    private <T> T inOriginalTrace(String traceParent, Supplier<T> send) {
        ReceiverContext<Map<String, String>> context = new ReceiverContext<>(Map::get);
        context.setCarrier(Map.of(OutboxService.TRACE_PARENT, traceParent));
        return Observation.createNotStarted(PUBLISH_OBSERVATION, () -> context, observationRegistry).observe(send);
    }

    private void awaitAcknowledgements(CompletableFuture<?> all) {
        try {
            all.get(properties.sendTimeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new OutboxPublishException("interrupted", ex);
        } catch (ExecutionException ex) {
            throw new OutboxPublishException(String.valueOf(ex.getCause()), ex.getCause());
        } catch (TimeoutException ex) {
            throw new OutboxPublishException("no acknowledgement within " + properties.sendTimeout(), ex);
        }
    }

    /** Rolls the batch back: nothing is marked, every event stays pending. */
    static class OutboxPublishException extends RuntimeException {

        OutboxPublishException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
