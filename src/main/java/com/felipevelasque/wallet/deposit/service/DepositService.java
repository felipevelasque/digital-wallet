package com.felipevelasque.wallet.deposit.service;

import com.felipevelasque.wallet.account.domain.Account;
import com.felipevelasque.wallet.account.repository.AccountRepository;
import com.felipevelasque.wallet.common.exception.ResourceNotFoundException;
import com.felipevelasque.wallet.deposit.dto.DepositRequest;
import com.felipevelasque.wallet.deposit.dto.DepositResponse;
import com.felipevelasque.wallet.idempotency.service.IdempotencyService;
import com.felipevelasque.wallet.idempotency.service.IdempotentResult;
import com.felipevelasque.wallet.ledger.domain.LedgerTransaction;
import com.felipevelasque.wallet.ledger.service.LedgerService;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DepositService {

    private final AccountRepository accountRepository;
    private final LedgerService ledgerService;
    private final IdempotencyService idempotencyService;

    public DepositService(
            AccountRepository accountRepository, LedgerService ledgerService, IdempotencyService idempotencyService) {
        this.accountRepository = accountRepository;
        this.ledgerService = ledgerService;
        this.idempotencyService = idempotencyService;
    }

    @Transactional
    public IdempotentResult<DepositResponse> deposit(UUID userId, String idempotencyKey, DepositRequest request) {
        return idempotencyService.execute(userId, idempotencyKey, "deposit", request, DepositResponse.class,
                () -> record(userId, request));
    }

    private DepositResponse record(UUID userId, DepositRequest request) {
        // Only the id: see AccountRepository#findIdByUserId.
        UUID accountId = accountRepository.findIdByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("ACCOUNT_NOT_FOUND", "Account not found."));

        LedgerTransaction transaction = ledgerService.deposit(accountId, request.amount(), request.description());

        // Already in the persistence context, locked and credited: no extra query.
        Account account = accountRepository.getReferenceById(accountId);
        return new DepositResponse(
                transaction.getId(), accountId, transaction.getAmount(), transaction.getDescription(),
                account.getBalance(), transaction.getCreatedAt());
    }
}
