package com.felipevelasque.wallet.ledger.service;

import com.felipevelasque.wallet.account.domain.Account;
import com.felipevelasque.wallet.account.repository.AccountRepository;
import com.felipevelasque.wallet.common.exception.ResourceNotFoundException;
import com.felipevelasque.wallet.ledger.domain.LedgerEntry;
import com.felipevelasque.wallet.ledger.domain.LedgerTransaction;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The only writer of ledger entries and balances (ADR 15). {@code MANDATORY}: the caller owns the
 * transaction, so the ledger write and the rest of its work commit or roll back as one.
 *
 * <p>Takes account ids, never entities (see {@code AccountRepository#findIdByUserId}).
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class LedgerService {

    private final LedgerTransactionRepository transactionRepository;
    private final LedgerEntryRepository entryRepository;
    private final AccountRepository accountRepository;
    private final Clock clock;

    LedgerService(LedgerTransactionRepository transactionRepository, LedgerEntryRepository entryRepository,
            AccountRepository accountRepository, Clock clock) {
        this.transactionRepository = transactionRepository;
        this.entryRepository = entryRepository;
        this.accountRepository = accountRepository;
        this.clock = clock;
    }

    /** SYSTEM is updated last, without a prior read, so its row lock lasts only until commit (ADR 16). */
    public LedgerTransaction deposit(UUID accountId, BigDecimal amount, String description) {
        Account account = lock(accountId);

        LedgerTransaction transaction = LedgerTransaction.deposit(account.getId(), amount, description, clock.instant());
        account.credit(transaction.getAmount());
        transactionRepository.save(transaction);

        int updated = accountRepository.addToSystemBalance(Account.SYSTEM_ACCOUNT_ID, transaction.getAmount().negate());
        if (updated != 1) {
            // Only if migration V1 did not run: a broken installation, not a client error.
            throw new IllegalStateException("SYSTEM account not found.");
        }
        return transaction;
    }

    public LedgerTransaction transfer(UUID sourceAccountId, UUID destinationAccountId, BigDecimal amount,
            String description) {
        return moveBetweenUsers(
                LedgerTransaction.transfer(sourceAccountId, destinationAccountId, amount, description, clock.instant()));
    }

    /** The caller passes the original payee as source and the original payer as destination. */
    public LedgerTransaction reverse(UUID sourceAccountId, UUID destinationAccountId, BigDecimal amount,
            String description) {
        return moveBetweenUsers(
                LedgerTransaction.reversal(sourceAccountId, destinationAccountId, amount, description, clock.instant()));
    }

    /**
     * Locks in ascending id order whatever the direction, so A→B and B→A cannot deadlock (ADR 18).
     * The transaction is built first, so invalid input never holds a lock.
     */
    private LedgerTransaction moveBetweenUsers(LedgerTransaction transaction) {
        UUID sourceAccountId = transaction.getSourceAccountId();
        UUID destinationAccountId = transaction.getDestinationAccountId();
        boolean sourceFirst = sourceAccountId.compareTo(destinationAccountId) < 0;
        Account first = lock(sourceFirst ? sourceAccountId : destinationAccountId);
        Account second = lock(sourceFirst ? destinationAccountId : sourceAccountId);
        Account source = sourceFirst ? first : second;
        Account destination = sourceFirst ? second : first;

        source.debit(transaction.getAmount());
        destination.credit(transaction.getAmount());
        return transactionRepository.save(transaction);
    }

    @Transactional(readOnly = true)
    public List<LedgerEntry> findLatestEntries(UUID accountId, int limit) {
        return entryRepository.findLatest(accountId, Limit.of(limit));
    }

    /** Entries strictly older than the given position, newest first (keyset pagination, ADR 21). */
    @Transactional(readOnly = true)
    public List<LedgerEntry> findEntriesBefore(UUID accountId, Instant createdAt, long entryId, int limit) {
        return entryRepository.findBefore(accountId, createdAt, entryId, Limit.of(limit));
    }

    private Account lock(UUID accountId) {
        return accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("ACCOUNT_NOT_FOUND", "Account not found."));
    }
}
