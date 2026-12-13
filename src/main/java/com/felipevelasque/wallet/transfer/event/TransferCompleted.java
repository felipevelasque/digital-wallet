package com.felipevelasque.wallet.transfer.event;

import com.felipevelasque.wallet.outbox.domain.IntegrationEvent;
import com.felipevelasque.wallet.transfer.domain.Transfer;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Public contract: change it only by adding a new version (ADR 31). */
public record TransferCompleted(UUID transferId, UUID payerAccountId, UUID payeeAccountId, BigDecimal amount,
        Instant completedAt) implements IntegrationEvent {

    public static final String TYPE = "transfer.completed.v1";

    public static TransferCompleted of(Transfer transfer) {
        return new TransferCompleted(transfer.getId(), transfer.getPayerAccountId(), transfer.getPayeeAccountId(),
                transfer.getAmount(), transfer.getUpdatedAt());
    }

    @Override
    public String eventType() {
        return TYPE;
    }

    @Override
    public String topic() {
        return TransferEvents.TOPIC;
    }

    @Override
    public String aggregateType() {
        return TransferEvents.AGGREGATE_TYPE;
    }

    @Override
    public UUID aggregateId() {
        return transferId;
    }
}
