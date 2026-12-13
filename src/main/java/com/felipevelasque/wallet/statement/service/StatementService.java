package com.felipevelasque.wallet.statement.service;

import com.felipevelasque.wallet.account.repository.AccountRepository;
import com.felipevelasque.wallet.common.exception.ResourceNotFoundException;
import com.felipevelasque.wallet.ledger.domain.LedgerEntry;
import com.felipevelasque.wallet.ledger.service.LedgerService;
import com.felipevelasque.wallet.statement.domain.StatementCursor;
import com.felipevelasque.wallet.statement.dto.StatementEntryResponse;
import com.felipevelasque.wallet.statement.dto.StatementResponse;
import com.felipevelasque.wallet.transfer.domain.Transfer;
import com.felipevelasque.wallet.transfer.repository.TransferRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StatementService {

    private final AccountRepository accountRepository;
    private final LedgerService ledgerService;
    private final TransferRepository transferRepository;

    public StatementService(AccountRepository accountRepository, LedgerService ledgerService,
            TransferRepository transferRepository) {
        this.accountRepository = accountRepository;
        this.ledgerService = ledgerService;
        this.transferRepository = transferRepository;
    }

    @Transactional(readOnly = true)
    public StatementResponse statementOf(UUID userId, String cursor, int size) {
        // Decoded before any query, so a bad cursor costs nothing.
        StatementCursor position = cursor == null ? null : StatementCursor.decode(cursor);
        UUID accountId = accountRepository.findIdByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("ACCOUNT_NOT_FOUND", "Account not found."));

        // One extra row tells whether another page exists, without a COUNT over the whole ledger.
        List<LedgerEntry> entries = position == null
                ? ledgerService.findLatestEntries(accountId, size + 1)
                : ledgerService.findEntriesBefore(accountId, position.createdAt(), position.entryId(), size + 1);

        boolean hasMore = entries.size() > size;
        List<LedgerEntry> page = hasMore ? entries.subList(0, size) : entries;
        String nextCursor = hasMore ? cursorAfter(page.getLast()) : null;
        Map<UUID, UUID> transferIds = transferIdsOf(page);
        List<StatementEntryResponse> items = page.stream()
                .map(entry -> StatementEntryResponse.from(entry, transferIds.get(entry.getTransaction().getId())))
                .toList();
        return new StatementResponse(items, nextCursor);
    }

    private Map<UUID, UUID> transferIdsOf(List<LedgerEntry> page) {
        if (page.isEmpty()) {
            return Map.of();
        }
        List<UUID> transactionIds = page.stream().map(entry -> entry.getTransaction().getId()).toList();
        Map<UUID, UUID> transferIds = new HashMap<>();
        for (Transfer transfer : transferRepository.findByLedgerTransactions(transactionIds)) {
            transferIds.put(transfer.getLedgerTransactionId(), transfer.getId());
            if (transfer.getReversalTransactionId() != null) {
                transferIds.put(transfer.getReversalTransactionId(), transfer.getId());
            }
        }
        return transferIds;
    }

    private static String cursorAfter(LedgerEntry entry) {
        return new StatementCursor(entry.getCreatedAt(), entry.getId()).encode();
    }
}
