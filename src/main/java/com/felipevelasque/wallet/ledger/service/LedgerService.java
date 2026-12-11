package com.felipevelasque.wallet.ledger.service;

import com.felipevelasque.wallet.account.domain.Account;
import com.felipevelasque.wallet.account.repository.AccountRepository;
import com.felipevelasque.wallet.common.exception.ResourceNotFoundException;
import com.felipevelasque.wallet.ledger.domain.LedgerTransaction;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The only writer of ledger entries and balances (ADRs 4, 5, 15). Every method records the
 * ledger transaction and updates the materialized balances together.
 *
 * <p>{@code Propagation.MANDATORY}: it refuses to run without a transaction already open.
 * The caller (e.g. {@code DepositService}) owns the transaction, so the ledger write and
 * everything else the caller does (later: the idempotency key) commit or roll back as one.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class LedgerService {

    private final LedgerTransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final Clock clock;

    LedgerService(
            LedgerTransactionRepository transactionRepository, AccountRepository accountRepository, Clock clock) {
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
        this.clock = clock;
    }

    /**
     * Money entering the wallet: SYSTEM → account.
     *
     * <ol>
     *   <li>Lock the user's account ({@code SELECT ... FOR UPDATE}) so concurrent deposits do
     *       not overwrite each other's balance.</li>
     *   <li>Build the ledger transaction (one DEBIT on SYSTEM, one CREDIT on the account).</li>
     *   <li>Credit the account through the domain method.</li>
     *   <li>Update the SYSTEM balance with one atomic UPDATE, as the <b>last</b> statement, so its
     *       row is locked only for the moment before commit (ADR 16).</li>
     * </ol>
     *
     * @param accountId the account to credit; must not be loaded in the current persistence context
     */
    public LedgerTransaction deposit(UUID accountId, BigDecimal amount, String description) {
        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("ACCOUNT_NOT_FOUND", "Account not found."));

        LedgerTransaction transaction = LedgerTransaction.deposit(account.getId(), amount, description, clock.instant());
        account.credit(transaction.getAmount());
        transactionRepository.save(transaction);

        int updated = accountRepository.addToSystemBalance(Account.SYSTEM_ACCOUNT_ID, transaction.getAmount().negate());
        if (updated != 1) {
            // Only possible if migration V1 did not run: a broken installation, not a client error.
            throw new IllegalStateException("SYSTEM account not found.");
        }
        return transaction;
    }
}
