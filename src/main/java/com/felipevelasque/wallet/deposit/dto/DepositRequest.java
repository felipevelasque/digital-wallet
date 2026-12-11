package com.felipevelasque.wallet.deposit.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Body of {@code POST /api/v1/deposits}.
 *
 * <p>{@code amount}: positive, at most 2 decimal places (cents) and at most
 * {@value #MAX_AMOUNT} per deposit (ADR 17). {@code BigDecimal}, never {@code double} (ADR 6).
 */
public record DepositRequest(
        @NotNull @Positive @Digits(integer = 17, fraction = 2) @DecimalMax(MAX_AMOUNT) BigDecimal amount,
        @Size(max = 255) String description) {

    public static final String MAX_AMOUNT = "10000.00";
}
