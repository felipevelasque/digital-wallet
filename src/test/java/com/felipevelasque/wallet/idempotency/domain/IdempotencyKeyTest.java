package com.felipevelasque.wallet.idempotency.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.felipevelasque.wallet.common.exception.InvalidRequestException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class IdempotencyKeyTest {

    @Test
    void acceptsAUuid() {
        String uuid = UUID.randomUUID().toString();

        assertThat(new IdempotencyKey(uuid).value()).isEqualTo(uuid);
    }

    @Test
    void acceptsUpTo255Characters() {
        assertThat(new IdempotencyKey("k".repeat(255)).value()).hasSize(255);
    }

    @ParameterizedTest
    @NullAndEmptySource
    void isRequired(String value) {
        assertThatThrownBy(() -> new IdempotencyKey(value))
                .isInstanceOf(InvalidRequestException.class)
                .hasFieldOrPropertyWithValue("code", "IDEMPOTENCY_KEY_REQUIRED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"has space", "tab\there", "acentuação", " "})
    void rejectsNonPrintableAsciiOrSpaces(String value) {
        assertThatThrownBy(() -> new IdempotencyKey(value))
                .isInstanceOf(InvalidRequestException.class)
                .hasFieldOrPropertyWithValue("code", "INVALID_IDEMPOTENCY_KEY");
    }

    @Test
    void rejectsMoreThan255Characters() {
        assertThatThrownBy(() -> new IdempotencyKey("k".repeat(256)))
                .hasFieldOrPropertyWithValue("code", "INVALID_IDEMPOTENCY_KEY");
    }
}
