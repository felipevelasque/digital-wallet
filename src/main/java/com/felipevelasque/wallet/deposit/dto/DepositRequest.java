package com.felipevelasque.wallet.deposit.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record DepositRequest(
        @NotNull @Positive @Digits(integer = 17, fraction = 2) @DecimalMax(MAX_AMOUNT) BigDecimal amount,
        @Size(max = 255) String description) {

    public static final String MAX_AMOUNT = "10000.00";
}
