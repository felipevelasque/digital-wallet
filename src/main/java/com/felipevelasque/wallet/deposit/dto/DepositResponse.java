package com.felipevelasque.wallet.deposit.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** The recorded deposit and the account balance right after it. */
public record DepositResponse(
        UUID transactionId, UUID accountId, BigDecimal amount, String description, BigDecimal balance,
        Instant createdAt) {
}
