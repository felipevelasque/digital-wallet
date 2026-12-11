package com.felipevelasque.wallet.deposit.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record DepositResponse(
        UUID transactionId, UUID accountId, BigDecimal amount, String description, BigDecimal balance,
        Instant createdAt) {
}
