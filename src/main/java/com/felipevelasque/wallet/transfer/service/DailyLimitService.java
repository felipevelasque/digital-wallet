package com.felipevelasque.wallet.transfer.service;

import com.felipevelasque.wallet.account.repository.AccountRepository;
import com.felipevelasque.wallet.common.exception.ResourceNotFoundException;
import com.felipevelasque.wallet.transfer.config.TransferProperties;
import com.felipevelasque.wallet.transfer.domain.DailyTransferUsage;
import com.felipevelasque.wallet.transfer.domain.DailyTransferUsageId;
import com.felipevelasque.wallet.transfer.dto.DailyLimitResponse;
import com.felipevelasque.wallet.transfer.repository.DailyTransferUsageRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DailyLimitService {

    private final DailyTransferUsageRepository usageRepository;
    private final AccountRepository accountRepository;
    private final TransferProperties properties;
    private final Clock clock;

    public DailyLimitService(DailyTransferUsageRepository usageRepository, AccountRepository accountRepository,
            TransferProperties properties, Clock clock) {
        this.usageRepository = usageRepository;
        this.accountRepository = accountRepository;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * {@code MANDATORY}: the usage must roll back with the transfer if, say, the balance is short.
     * Takes the transfer's own timestamp, so the transfer and its usage always fall on the same day.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void consume(UUID accountId, BigDecimal amount, Instant at) {
        DailyTransferUsageId id = new DailyTransferUsageId(accountId, properties.dayOf(at));
        usageRepository.insertIfAbsent(id.accountId(), id.usageDate());
        DailyTransferUsage usage = usageRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new IllegalStateException("Daily usage row vanished after insert."));
        usage.consume(amount, limit());
    }

    @Transactional(readOnly = true)
    public DailyLimitResponse limitOf(UUID userId) {
        UUID accountId = accountRepository.findIdByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("ACCOUNT_NOT_FOUND", "Account not found."));
        LocalDate today = properties.dayOf(clock.instant());
        BigDecimal limit = limit();
        return usageRepository.findById(new DailyTransferUsageId(accountId, today))
                .map(usage -> new DailyLimitResponse(today, limit, usage.getAmountUsed(), usage.remaining(limit)))
                .orElseGet(() -> new DailyLimitResponse(today, limit, BigDecimal.ZERO.setScale(2), limit));
    }

    private BigDecimal limit() {
        return properties.dailyLimit().setScale(2, RoundingMode.UNNECESSARY);
    }
}
