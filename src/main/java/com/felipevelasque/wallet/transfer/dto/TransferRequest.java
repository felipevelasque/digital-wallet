package com.felipevelasque.wallet.transfer.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Body of {@code POST /api/v1/transfers}.
 *
 * <p>{@code payee}: who receives, identified like a Pix key: an e-mail or a CPF/CNPJ
 * (with or without punctuation). {@code amount}: positive, cents at most,
 * at most {@value #MAX_AMOUNT} per transfer.
 */
public record TransferRequest(
        @NotBlank @Size(max = 255) String payee,
        @NotNull @Positive @Digits(integer = 17, fraction = 2) @DecimalMax(MAX_AMOUNT) BigDecimal amount,
        @Size(max = 255) String description) {

    public static final String MAX_AMOUNT = "10000.00";
}
