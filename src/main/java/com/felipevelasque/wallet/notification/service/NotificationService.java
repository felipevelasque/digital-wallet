package com.felipevelasque.wallet.notification.service;

import com.felipevelasque.wallet.notification.domain.Notification;
import com.felipevelasque.wallet.transfer.event.TransferCompleted;
import com.felipevelasque.wallet.transfer.event.TransferReversed;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Idempotent consumer (ADR 32): the claim and the notification commit together. */
@Service
public class NotificationService {

    public static final String CONSUMER = "notification-service";

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository repository;
    private final ProcessedEvents processedEvents;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    NotificationService(NotificationRepository repository, ProcessedEvents processedEvents, JsonMapper jsonMapper,
            Clock clock) {
        this.repository = repository;
        this.processedEvents = processedEvents;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    @Transactional
    public void handle(UUID eventId, String eventType, String payload) {
        Instant now = clock.instant();
        if (!processedEvents.claim(CONSUMER, eventId, now)) {
            log.info("Skipping event {} ({}): already processed", eventId, eventType);
            return;
        }
        switch (eventType) {
            case TransferCompleted.TYPE -> {
                TransferCompleted event = jsonMapper.readValue(payload, TransferCompleted.class);
                notify(Notification.transferReceived(event.payeeAccountId(), eventId, event.amount(), now));
            }
            case TransferReversed.TYPE -> {
                TransferReversed event = jsonMapper.readValue(payload, TransferReversed.class);
                notify(Notification.transferReversed(event.payerAccountId(), eventId, event.amount(), now));
            }
            // A producer may add event types before this consumer knows them; that is not an error.
            default -> log.info("Ignoring event {} of unknown type {}", eventId, eventType);
        }
    }

    private void notify(Notification notification) {
        repository.save(notification);
        log.info("Notification {} created for event {}", notification.getId(), notification.getEventId());
    }
}
