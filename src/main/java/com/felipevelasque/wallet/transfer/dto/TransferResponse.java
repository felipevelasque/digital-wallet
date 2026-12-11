package com.felipevelasque.wallet.transfer.dto;

import com.felipevelasque.wallet.ledger.domain.LedgerTransaction;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** No balance on purpose: the payee reads this too. */
public record TransferResponse(
        UUID id, UUID payerAccountId, UUID payeeAccountId, BigDecimal amount, String description,
        Instant createdAt) {

    public static TransferResponse from(LedgerTransaction transaction) {
        return new TransferResponse(
                transaction.getId(), transaction.getSourceAccountId(), transaction.getDestinationAccountId(),
                transaction.getAmount(), transaction.getDescription(), transaction.getCreatedAt());
    }
}
