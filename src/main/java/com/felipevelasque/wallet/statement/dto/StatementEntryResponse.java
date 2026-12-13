package com.felipevelasque.wallet.statement.dto;

import com.felipevelasque.wallet.ledger.domain.EntryDirection;
import com.felipevelasque.wallet.ledger.domain.LedgerEntry;
import com.felipevelasque.wallet.ledger.domain.LedgerTransaction;
import com.felipevelasque.wallet.ledger.domain.LedgerTransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * No counterparty data: details of a transfer come from {@code GET /api/v1/transfers/{transferId}},
 * which checks access. {@code transferId} is set for transfers and their reversals, null for deposits.
 */
public record StatementEntryResponse(
        UUID transactionId, UUID transferId, LedgerTransactionType type, EntryDirection direction,
        BigDecimal amount, String description, Instant createdAt) {

    public static StatementEntryResponse from(LedgerEntry entry, UUID transferId) {
        LedgerTransaction transaction = entry.getTransaction();
        return new StatementEntryResponse(
                transaction.getId(), transferId, transaction.getType(), entry.getDirection(), entry.getAmount(),
                transaction.getDescription(), entry.getCreatedAt());
    }
}
