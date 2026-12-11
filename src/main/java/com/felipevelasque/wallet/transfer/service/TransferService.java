package com.felipevelasque.wallet.transfer.service;

import com.felipevelasque.wallet.account.repository.AccountRepository;
import com.felipevelasque.wallet.common.exception.ResourceNotFoundException;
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

/**
 * Orchestrates a transfer: resolves who pays and who receives, applies the transfer rules and
 * asks the ledger to move the money. Opens the database transaction that {@link LedgerService} requires.
 */
@Service
public class TransferService {

    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final LedgerService ledgerService;

    public TransferService(
            UserRepository userRepository, AccountRepository accountRepository, LedgerService ledgerService) {
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.ledgerService = ledgerService;
    }

    @Transactional
    public TransferResponse transfer(UUID payerUserId, TransferRequest request) {
        UUID payeeUserId = findPayee(request.payee())
                .orElseThrow(() -> new ResourceNotFoundException("PAYEE_NOT_FOUND", "Payee not found."));
        if (payeeUserId.equals(payerUserId)) {
            throw new SelfTransferException();
        }

        // Only ids: the ledger loads and locks the entities itself, in a safe order.
        UUID payerAccountId = accountIdOf(payerUserId);
        UUID payeeAccountId = accountIdOf(payeeUserId);

        LedgerTransaction transaction =
                ledgerService.transfer(payerAccountId, payeeAccountId, request.amount(), request.description());
        return TransferResponse.from(transaction);
    }

    /**
     * Visible only to the payer and the payee. Anyone else gets 404, not 403: a 403 would
     * confirm that the id exists.
     */
    @Transactional(readOnly = true)
    public TransferResponse getTransfer(UUID userId, UUID transferId) {
        UUID accountId = accountIdOf(userId);
        return ledgerService.findTransaction(transferId)
                .filter(transaction -> transaction.getType() == LedgerTransactionType.TRANSFER)
                .filter(transaction -> transaction.involves(accountId))
                .map(TransferResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("TRANSFER_NOT_FOUND", "Transfer not found."));
    }

    /** Like a Pix key: anything with "@" is an e-mail, anything else must be a valid CPF/CNPJ. */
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
