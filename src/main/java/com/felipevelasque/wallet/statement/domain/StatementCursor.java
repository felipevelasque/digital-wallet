package com.felipevelasque.wallet.statement.domain;

import com.felipevelasque.wallet.common.exception.InvalidRequestException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.Objects;

/**
 * The position of the last entry a page returned. Opaque to clients (Base64URL), so its format can
 * change without breaking them. Not signed: a forged cursor only moves inside the caller's own
 * statement, because the query is always scoped to the account from the token (ADR 21).
 */
public record StatementCursor(Instant createdAt, long entryId) {

    private static final int MAX_ENCODED_LENGTH = 100;
    private static final char SEPARATOR = '|';

    public StatementCursor {
        Objects.requireNonNull(createdAt, "createdAt");
    }

    public String encode() {
        String raw = createdAt.toString() + SEPARATOR + entryId;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public static StatementCursor decode(String encoded) {
        if (encoded == null || encoded.isEmpty() || encoded.length() > MAX_ENCODED_LENGTH) {
            throw invalid();
        }
        try {
            String raw = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
            int separator = raw.indexOf(SEPARATOR);
            if (separator < 0) {
                throw invalid();
            }
            return new StatementCursor(
                    Instant.parse(raw.substring(0, separator)), Long.parseLong(raw.substring(separator + 1)));
        } catch (IllegalArgumentException | DateTimeParseException ex) {
            throw invalid();
        }
    }

    private static InvalidRequestException invalid() {
        return new InvalidRequestException("INVALID_CURSOR", "The cursor is invalid. Use the nextCursor of a previous page.");
    }
}
