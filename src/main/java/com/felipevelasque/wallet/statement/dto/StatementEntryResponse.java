package com.felipevelasque.wallet.statement.dto;

import com.felipevelasque.wallet.ledger.domain.EntryDirection;
import com.felipevelasque.wallet.ledger.domain.LedgerEntry;
import com.felipevelasque.wallet.ledger.domain.LedgerTransaction;
import com.felipevelasque.wallet.ledger.domain.LedgerTransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** No counterparty data: details of a transfer come from {@code GET /api/v1/transfers/{id}}, which checks access. */
public record StatementEntryResponse(
        UUID transactionId, LedgerTransactionType type, EntryDirection direction, BigDecimal amount,
        String description, Instant createdAt) {

    public static StatementEntryResponse from(LedgerEntry entry) {
        LedgerTransaction transaction = entry.getTransaction();
        return new StatementEntryResponse(
                transaction.getId(), transaction.getType(), entry.getDirection(), entry.getAmount(),
                transaction.getDescription(), entry.getCreatedAt());
    }
}
