package com.felipevelasque.wallet.outbox.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.felipevelasque.wallet.outbox.config.OutboxProperties;
import com.felipevelasque.wallet.outbox.domain.IntegrationEvent;
import com.felipevelasque.wallet.outbox.domain.OutboxEvent;
import com.felipevelasque.wallet.outbox.service.OutboxRelay.OutboxPublishException;
import io.micrometer.observation.ObservationRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class OutboxRelayTest {

    private static final Instant NOW = Instant.parse("2026-12-13T12:00:00Z");

    @Mock
    private OutboxEventRepository repository;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @Mock
    private TransactionTemplate transactionTemplate;

    private OutboxRelay relay;

    @BeforeEach
    void setUp() {
        relay = relayWithBatchSize(100);
        when(transactionTemplate.execute(any())).thenAnswer(
                invocation -> invocation.<TransactionCallback<Integer>>getArgument(0).doInTransaction(null));
    }

    @Test
    void sendsEachEventKeyedByItsAggregateWithIdAndTypeHeadersThenMarksItPublished() {
        OutboxEvent event = pendingEvent();
        when(repository.lockPending(100)).thenReturn(List.of(event));
        when(kafkaTemplate.send(anyRecord())).thenReturn(acknowledged());

        assertThat(relay.publishPending()).isOne();

        ArgumentCaptor<ProducerRecord<String, String>> sent = ArgumentCaptor.captor();
        verify(kafkaTemplate).send(sent.capture());
        ProducerRecord<String, String> record = sent.getValue();
        assertThat(record.topic()).isEqualTo("samples");
        assertThat(record.key()).isEqualTo(event.getAggregateId().toString());
        assertThat(record.value()).isEqualTo("{\"n\":1}");
        assertThat(header(record, OutboxRelay.EVENT_ID_HEADER)).isEqualTo(event.getId().toString());
        assertThat(header(record, OutboxRelay.EVENT_TYPE_HEADER)).isEqualTo("sample.happened.v1");
        assertThat(event.getPublishedAt()).isEqualTo(NOW);
    }

    @Test
    void nothingPendingSendsNothing() {
        when(repository.lockPending(100)).thenReturn(List.of());

        assertThat(relay.publishPending()).isZero();

        verify(kafkaTemplate, never()).send(anyRecord());
    }

    @Test
    void failedSendLeavesTheWholeBatchPending() {
        OutboxEvent ok = pendingEvent();
        OutboxEvent failing = pendingEvent();
        when(repository.lockPending(100)).thenReturn(List.of(ok, failing));
        when(kafkaTemplate.send(anyRecord()))
                .thenReturn(acknowledged())
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker down")));

        assertThatThrownBy(relay::publishPending).isInstanceOf(OutboxPublishException.class)
                .hasMessageContaining("broker down");

        assertThat(ok.isPublished()).isFalse();
        assertThat(failing.isPublished()).isFalse();
    }

    @Test
    void sendThatFailsBeforeReturningAFutureStopsTheBatch() {
        OutboxEvent first = pendingEvent();
        OutboxEvent second = pendingEvent();
        when(repository.lockPending(100)).thenReturn(List.of(first, second));
        when(kafkaTemplate.send(anyRecord())).thenThrow(new IllegalStateException("no metadata"));

        assertThatThrownBy(relay::publishPending).isInstanceOf(OutboxPublishException.class)
                .hasMessageContaining("no metadata");

        verify(kafkaTemplate, times(1)).send(anyRecord());
        assertThat(first.isPublished()).isFalse();
    }

    @Test
    void missingAcknowledgementTimesOutAndLeavesTheEventPending() {
        relay = new OutboxRelay(repository, kafkaTemplate, transactionTemplate, ObservationRegistry.NOOP,
                new OutboxProperties(Duration.ofMillis(500), 100, Duration.ofMillis(50)),
                Clock.fixed(NOW, ZoneOffset.UTC));
        OutboxEvent event = pendingEvent();
        when(repository.lockPending(100)).thenReturn(List.of(event));
        when(kafkaTemplate.send(anyRecord())).thenReturn(new CompletableFuture<>());

        assertThatThrownBy(relay::publishPending).isInstanceOf(OutboxPublishException.class)
                .hasMessageContaining("no acknowledgement");
        assertThat(event.isPublished()).isFalse();
    }

    @Test
    void scheduledRunKeepsGoingWhileBatchesAreFullAndSwallowsKafkaFailures() {
        relay = relayWithBatchSize(1);
        when(repository.lockPending(anyInt()))
                .thenReturn(List.of(pendingEvent()))
                .thenReturn(List.of(pendingEvent()))
                .thenReturn(List.of(pendingEvent()));
        when(kafkaTemplate.send(anyRecord()))
                .thenReturn(acknowledged())
                .thenReturn(acknowledged())
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker down")));

        relay.relay();

        verify(kafkaTemplate, times(3)).send(anyRecord());
    }

    private OutboxRelay relayWithBatchSize(int batchSize) {
        return new OutboxRelay(repository, kafkaTemplate, transactionTemplate, ObservationRegistry.NOOP,
                new OutboxProperties(Duration.ofMillis(500), batchSize, Duration.ofSeconds(1)),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static OutboxEvent pendingEvent() {
        OutboxEvent event = OutboxEvent.of(new SampleEvent(UUID.randomUUID()), "{\"n\":1}", null, NOW.minusSeconds(1));
        ReflectionTestUtils.setField(event, "id", UUID.randomUUID());
        return event;
    }

    private static ProducerRecord<String, String> anyRecord() {
        return ArgumentMatchers.any();
    }

    private static CompletableFuture<SendResult<String, String>> acknowledged() {
        return CompletableFuture.completedFuture(null);
    }

    private static String header(ProducerRecord<String, String> record, String name) {
        return new String(record.headers().lastHeader(name).value(), StandardCharsets.UTF_8);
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
