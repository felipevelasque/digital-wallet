package com.felipevelasque.wallet.transfer.dto;

import com.felipevelasque.wallet.transfer.domain.Transfer;
import com.felipevelasque.wallet.transfer.domain.TransferStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** No balance on purpose: the payee reads this too. */
public record TransferResponse(
        UUID id, UUID payerAccountId, UUID payeeAccountId, BigDecimal amount, String description,
        TransferStatus status, String failureReason, Instant createdAt, Instant updatedAt) {

    public static TransferResponse from(Transfer transfer) {
        return new TransferResponse(
                transfer.getId(), transfer.getPayerAccountId(), transfer.getPayeeAccountId(), transfer.getAmount(),
                transfer.getDescription(), transfer.getStatus(), transfer.getFailureReason(),
                transfer.getCreatedAt(), transfer.getUpdatedAt());
    }
}
