package com.felipevelasque.wallet.transfer.service;

import com.felipevelasque.wallet.account.repository.AccountRepository;
import com.felipevelasque.wallet.common.exception.ResourceNotFoundException;
import com.felipevelasque.wallet.idempotency.service.IdempotencyService;
import com.felipevelasque.wallet.idempotency.service.IdempotentResult;
import com.felipevelasque.wallet.ledger.domain.LedgerTransaction;
import com.felipevelasque.wallet.ledger.service.LedgerService;
import com.felipevelasque.wallet.outbox.service.OutboxService;
import com.felipevelasque.wallet.transfer.domain.SelfTransferException;
import com.felipevelasque.wallet.transfer.domain.Transfer;
import com.felipevelasque.wallet.transfer.dto.TransferRequest;
import com.felipevelasque.wallet.transfer.dto.TransferResponse;
import com.felipevelasque.wallet.transfer.event.TransferCompleted;
import com.felipevelasque.wallet.transfer.event.TransferReversed;
import com.felipevelasque.wallet.transfer.repository.TransferRepository;
import com.felipevelasque.wallet.user.domain.Document;
import com.felipevelasque.wallet.user.domain.User;
import com.felipevelasque.wallet.user.repository.UserRepository;
import java.time.Clock;
import java.util.Map;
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
    private final TransferRepository transferRepository;
    private final DailyLimitService dailyLimitService;
    private final OutboxService outboxService;
    private final TransferOutcomes outcomes;
    private final Clock clock;

    TransferService(UserRepository userRepository, AccountRepository accountRepository,
            LedgerService ledgerService, IdempotencyService idempotencyService,
            TransferRepository transferRepository, DailyLimitService dailyLimitService, OutboxService outboxService,
            TransferOutcomes outcomes, Clock clock) {
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.ledgerService = ledgerService;
        this.idempotencyService = idempotencyService;
        this.transferRepository = transferRepository;
        this.dailyLimitService = dailyLimitService;
        this.outboxService = outboxService;
        this.outcomes = outcomes;
        this.clock = clock;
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

        Transfer transfer = Transfer.request(payerAccountId, payeeAccountId, request.amount(),
                request.description(), clock.instant());
        // No external authorizer until Phase 3: the checks above and the daily limit are the
        // authorization (ADR 27). Lock order: payer's daily usage, then both accounts (ADR 29).
        dailyLimitService.consume(payerAccountId, transfer.getAmount(), transfer.getCreatedAt());
        transfer.authorize(clock.instant());
        LedgerTransaction transaction =
                ledgerService.transfer(payerAccountId, payeeAccountId, transfer.getAmount(), transfer.getDescription());
        transfer.complete(transaction.getId(), clock.instant());
        Transfer saved = transferRepository.save(transfer);
        outboxService.record(TransferCompleted.of(saved));
        outcomes.completed(saved.getId());
        return TransferResponse.from(saved);
    }

    @Transactional
    public IdempotentResult<TransferResponse> reverse(UUID userId, String idempotencyKey, UUID transferId) {
        return idempotencyService.execute(userId, idempotencyKey, "transfer-reversal",
                Map.of("transferId", transferId), TransferResponse.class, () -> undo(userId, transferId));
    }

    /**
     * Two reversals of one transfer are expected (double click, two devices), so the transfer row is
     * locked: the second waits, then finds REVERSED. Lock order is always this transfer first, then
     * both accounts in ascending id order inside the ledger, so it cannot deadlock (ADR 28).
     */
    private TransferResponse undo(UUID userId, UUID transferId) {
        UUID accountId = accountIdOf(userId);
        Transfer transfer = transferRepository.findByIdForUpdate(transferId)
                .filter(found -> found.involves(accountId))
                .orElseThrow(TransferService::transferNotFound);
        transfer.checkReversibleBy(accountId, clock.instant());

        LedgerTransaction reversal = ledgerService.reverse(transfer.getPayeeAccountId(), transfer.getPayerAccountId(),
                transfer.getAmount(), transfer.getDescription());
        transfer.reverse(reversal.getId(), clock.instant());
        outboxService.record(TransferReversed.of(transfer));
        outcomes.reversed(transfer.getId());
        return TransferResponse.from(transfer);
    }

    /** Anyone but the payer and the payee gets 404, not 403: a 403 would confirm the id exists. */
    @Transactional(readOnly = true)
    public TransferResponse getTransfer(UUID userId, UUID transferId) {
        UUID accountId = accountIdOf(userId);
        return transferRepository.findById(transferId)
                .filter(transfer -> transfer.involves(accountId))
                .map(TransferResponse::from)
                .orElseThrow(TransferService::transferNotFound);
    }

    private static ResourceNotFoundException transferNotFound() {
        return new ResourceNotFoundException("TRANSFER_NOT_FOUND", "Transfer not found.");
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
