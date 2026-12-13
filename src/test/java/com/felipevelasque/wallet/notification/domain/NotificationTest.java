package com.felipevelasque.wallet.notification.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NotificationTest {

    private static final Instant NOW = Instant.parse("2026-12-13T12:00:00Z");

    @Test
    void transferReceivedTellsThePayeeTheAmount() {
        UUID account = UUID.randomUUID();
        UUID event = UUID.randomUUID();

        Notification notification = Notification.transferReceived(account, event, new BigDecimal("1500.00"), NOW);

        assertThat(notification.getAccountId()).isEqualTo(account);
        assertThat(notification.getEventId()).isEqualTo(event);
        assertThat(notification.getType()).isEqualTo(NotificationType.TRANSFER_RECEIVED);
        assertThat(notification.getMessage()).isEqualTo("You received R$ 1500.00.");
        assertThat(notification.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void transferReversedTellsThePayerTheMoneyCameBack() {
        Notification notification =
                Notification.transferReversed(UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("20.00"), NOW);

        assertThat(notification.getType()).isEqualTo(NotificationType.TRANSFER_REVERSED);
        assertThat(notification.getMessage()).isEqualTo("A transfer of R$ 20.00 was reversed and returned to you.");
    }
}
