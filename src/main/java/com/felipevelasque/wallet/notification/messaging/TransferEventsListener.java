package com.felipevelasque.wallet.notification.messaging;

import com.felipevelasque.wallet.notification.service.NotificationService;
import com.felipevelasque.wallet.outbox.service.OutboxRelay;
import com.felipevelasque.wallet.transfer.event.TransferEvents;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** The offset is committed after {@code handle} returns: a crash before that redelivers the event. */
@Component
class TransferEventsListener {

    private final NotificationService notificationService;

    TransferEventsListener(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @KafkaListener(topics = TransferEvents.TOPIC, groupId = NotificationService.CONSUMER)
    void on(ConsumerRecord<String, String> record) {
        UUID eventId = UUID.fromString(header(record, OutboxRelay.EVENT_ID_HEADER));
        notificationService.handle(eventId, header(record, OutboxRelay.EVENT_TYPE_HEADER), record.value());
    }

    private static String header(ConsumerRecord<String, String> record, String name) {
        Header header = record.headers().lastHeader(name);
        if (header == null) {
            throw new IllegalArgumentException("Missing header " + name);
        }
        return new String(header.value(), StandardCharsets.UTF_8);
    }
}
