package com.felipevelasque.wallet.transfer.service;

import com.felipevelasque.wallet.account.repository.AccountRepository;
import com.felipevelasque.wallet.common.exception.ResourceNotFoundException;
import com.felipevelasque.wallet.idempotency.service.IdempotencyService;
import com.felipevelasque.wallet.idempotency.service.IdempotentResult;
import com.felipevelasque.wallet.ledger.domain.LedgerTransaction;
import com.felipevelasque.wallet.ledger.domain.LedgerTransactionType;
import com.felipevelasque.wallet.ledger.service.LedgerService;
import com.felipevelasque.wallet.transfer.domain.SelfTransferException;
import com.felipevelasque.wallet.transfer.dto.TransferRequest;
import com.felipevelasque.wallet.transfer.dto.TransferResponse;
import com.felipevelasque.wallet.user.domain.Document;
import com.felipevelasque.wallet.user.domain.User;
import com.felipevelasque.wallet.user.repository.UserRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransferService {

    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final LedgerService ledgerService;
    private final IdempotencyService idempotencyService;

    public TransferService(UserRepository userRepository, AccountRepository accountRepository,
            LedgerService ledgerService, IdempotencyService idempotencyService) {
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.ledgerService = ledgerService;
        this.idempotencyService = idempotencyService;
    }

    @Transactional
    public IdempotentResult<TransferResponse> transfer(UUID payerUserId, String idempotencyKey,
            TransferRequest request) {
        return idempotencyService.execute(payerUserId, idempotencyKey, "transfer", request, TransferResponse.class,
                () -> move(payerUserId, request));
    }

    private TransferResponse move(UUID payerUserId, TransferRequest request) {
        UUID payeeUserId = findPayee(request.payee())
                .orElseThrow(() -> new ResourceNotFoundException("PAYEE_NOT_FOUND", "Payee not found."));
        if (payeeUserId.equals(payerUserId)) {
            throw new SelfTransferException();
        }

        // Only ids: see AccountRepository#findIdByUserId.
        UUID payerAccountId = accountIdOf(payerUserId);
        UUID payeeAccountId = accountIdOf(payeeUserId);

        LedgerTransaction transaction =
                ledgerService.transfer(payerAccountId, payeeAccountId, request.amount(), request.description());
        return TransferResponse.from(transaction);
    }

    /** Anyone but the payer and the payee gets 404, not 403: a 403 would confirm the id exists. */
    @Transactional(readOnly = true)
    public TransferResponse getTransfer(UUID userId, UUID transferId) {
        UUID accountId = accountIdOf(userId);
        return ledgerService.findTransaction(transferId)
                .filter(transaction -> transaction.getType() == LedgerTransactionType.TRANSFER)
                .filter(transaction -> transaction.involves(accountId))
                .map(TransferResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("TRANSFER_NOT_FOUND", "Transfer not found."));
    }

    private Optional<UUID> findPayee(String payee) {
        if (payee.contains("@")) {
            return userRepository.findIdByEmail(User.normalizeEmail(payee));
        }
        return userRepository.findIdByDocument(Document.of(payee));
    }

    private UUID accountIdOf(UUID userId) {
        return accountRepository.findIdByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("ACCOUNT_NOT_FOUND", "Account not found."));
    }
}
