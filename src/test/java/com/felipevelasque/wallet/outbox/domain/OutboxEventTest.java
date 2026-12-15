package com.felipevelasque.wallet.outbox.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OutboxEventTest {

    private static final Instant NOW = Instant.parse("2026-12-13T12:00:00Z");

    private final IntegrationEvent event = new SampleEvent(UUID.randomUUID());

    @Test
    void copiesTheRoutingDataOfItsEventAndStartsPending() {
        OutboxEvent outbox = OutboxEvent.of(event, "{}", null, NOW);

        assertThat(outbox.getAggregateType()).isEqualTo("sample");
        assertThat(outbox.getAggregateId()).isEqualTo(event.aggregateId());
        assertThat(outbox.getEventType()).isEqualTo("sample.happened.v1");
        assertThat(outbox.getTopic()).isEqualTo("samples");
        assertThat(outbox.getPayload()).isEqualTo("{}");
        assertThat(outbox.getOccurredAt()).isEqualTo(NOW);
        assertThat(outbox.isPublished()).isFalse();
    }

    @Test
    void isPublishedOnlyOnce() {
        OutboxEvent outbox = OutboxEvent.of(event, "{}", null, NOW);

        outbox.markPublished(NOW.plusSeconds(1));

        assertThat(outbox.isPublished()).isTrue();
        assertThat(outbox.getPublishedAt()).isEqualTo(NOW.plusSeconds(1));
        assertThatIllegalStateException().isThrownBy(() -> outbox.markPublished(NOW.plusSeconds(2)));
    }

    record SampleEvent(UUID aggregateId) implements IntegrationEvent {

        @Override
        public String eventType() {
            return "sample.happened.v1";
        }

        @Override
        public String topic() {
            return "samples";
        }

        @Override
        public String aggregateType() {
            return "sample";
        }
    }
}
