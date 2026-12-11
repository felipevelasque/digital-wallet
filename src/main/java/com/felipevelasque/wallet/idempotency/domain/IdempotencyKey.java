package com.felipevelasque.wallet.idempotency.domain;

import com.felipevelasque.wallet.common.exception.InvalidRequestException;

/**
 * The value of the {@code Idempotency-Key} header. Any printable ASCII string without spaces,
 * up to 255 characters; clients are expected to send a UUID.
 */
public record IdempotencyKey(String value) {

    public static final String HEADER = "Idempotency-Key";
    private static final int MAX_LENGTH = 255;

    public IdempotencyKey {
        if (value == null || value.isEmpty()) {
            throw new InvalidRequestException(
                    "IDEMPOTENCY_KEY_REQUIRED", "The Idempotency-Key header is required.");
        }
        if (value.length() > MAX_LENGTH || !value.chars().allMatch(c -> c > 0x20 && c < 0x7F)) {
            throw new InvalidRequestException("INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key must have up to 255 printable ASCII characters, without spaces.");
        }
    }
}
