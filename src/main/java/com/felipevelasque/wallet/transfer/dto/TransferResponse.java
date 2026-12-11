package com.felipevelasque.wallet.transfer.dto;

import com.felipevelasque.wallet.ledger.domain.LedgerTransaction;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A transfer as seen by either side. It carries no balance on purpose: the payee can read
 * this too, and must not learn the payer's balance.
 */
public record TransferResponse(
        UUID id, UUID payerAccountId, UUID payeeAccountId, BigDecimal amount, String description,
        Instant createdAt) {

    public static TransferResponse from(LedgerTransaction transaction) {
        return new TransferResponse(
                transaction.getId(), transaction.getSourceAccountId(), transaction.getDestinationAccountId(),
                transaction.getAmount(), transaction.getDescription(), transaction.getCreatedAt());
    }
}
