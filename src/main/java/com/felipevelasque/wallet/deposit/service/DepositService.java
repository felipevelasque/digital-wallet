package com.felipevelasque.wallet.deposit.service;

import com.felipevelasque.wallet.account.domain.Account;
import com.felipevelasque.wallet.account.repository.AccountRepository;
import com.felipevelasque.wallet.common.exception.ResourceNotFoundException;
import com.felipevelasque.wallet.deposit.dto.DepositRequest;
import com.felipevelasque.wallet.deposit.dto.DepositResponse;
import com.felipevelasque.wallet.ledger.domain.LedgerTransaction;
import com.felipevelasque.wallet.ledger.service.LedgerService;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orchestrates a deposit: finds the user's account and asks the ledger to record it.
 * Opens the database transaction that {@link LedgerService} requires.
 */
@Service
public class DepositService {

    private final AccountRepository accountRepository;
    private final LedgerService ledgerService;

    public DepositService(AccountRepository accountRepository, LedgerService ledgerService) {
        this.accountRepository = accountRepository;
        this.ledgerService = ledgerService;
    }

    @Transactional
    public DepositResponse deposit(UUID userId, DepositRequest request) {
        // Only the id: the ledger loads (and locks) the entity itself. See AccountRepository#findIdByUserId.
        UUID accountId = accountRepository.findIdByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("ACCOUNT_NOT_FOUND", "Account not found."));

        LedgerTransaction transaction = ledgerService.deposit(accountId, request.amount(), request.description());

        // Already in the persistence context (locked and credited by the ledger): no extra query.
        Account account = accountRepository.getReferenceById(accountId);
        return new DepositResponse(
                transaction.getId(), accountId, transaction.getAmount(), transaction.getDescription(),
                account.getBalance(), transaction.getCreatedAt());
    }
}
