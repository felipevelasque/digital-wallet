package com.felipevelasque.wallet.statement.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.felipevelasque.wallet.common.exception.InvalidRequestException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class StatementCursorTest {

    @Test
    void decodesWhatItEncodes() {
        StatementCursor cursor = new StatementCursor(Instant.parse("2026-12-11T14:03:07.123456Z"), 42L);

        assertThat(StatementCursor.decode(cursor.encode())).isEqualTo(cursor);
    }

    @Test
    void isUrlSafe() {
        String encoded = new StatementCursor(Instant.parse("2026-12-11T14:03:07.123456Z"), Long.MAX_VALUE).encode();

        assertThat(encoded).matches("[A-Za-z0-9_-]+");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"not base64!", "%%%"})
    void rejectsMalformedInput(String encoded) {
        assertInvalid(encoded);
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-separator", "yesterday|42", "2026-12-11T14:03:07Z|abc", "2026-12-11T14:03:07Z|"})
    void rejectsWellEncodedGarbage(String raw) {
        assertInvalid(Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void rejectsOversizedInputBeforeDecoding() {
        assertInvalid("A".repeat(101));
    }

    private static void assertInvalid(String encoded) {
        assertThatThrownBy(() -> StatementCursor.decode(encoded))
                .isInstanceOf(InvalidRequestException.class)
                .hasFieldOrPropertyWithValue("code", "INVALID_CURSOR");
    }
}
