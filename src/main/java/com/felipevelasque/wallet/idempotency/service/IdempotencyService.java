package com.felipevelasque.wallet.idempotency.service;

import com.felipevelasque.wallet.idempotency.domain.IdempotencyKey;
import com.felipevelasque.wallet.idempotency.domain.IdempotencyKeyReusedException;
import com.felipevelasque.wallet.idempotency.domain.IdempotencyRecord;
import com.felipevelasque.wallet.idempotency.domain.IdempotencyRecordId;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs an operation at most once per (user, key) (ADR 20). {@code MANDATORY}: the key is claimed
 * and completed in the caller's transaction, so it is stored if and only if the operation commits.
 * A failed operation leaves no key behind, and a retry runs it again.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class IdempotencyService {

    private final IdempotencyRecordRepository repository;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    IdempotencyService(IdempotencyRecordRepository repository, JsonMapper jsonMapper, Clock clock) {
        this.repository = repository;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    /**
     * @param operation part of the fingerprint, so one key cannot be reused across endpoints
     * @param request   the parsed request: formatting differences in the JSON do not matter
     */
    public <T> IdempotentResult<T> execute(UUID userId, String rawKey, String operation, Object request,
            Class<T> responseType, Supplier<T> action) {
        IdempotencyKey key = new IdempotencyKey(rawKey);
        String requestHash = fingerprint(operation, request);

        boolean claimed = repository.insertIfAbsent(userId, key.value(), requestHash, clock.instant()) == 1;
        IdempotencyRecord record = repository.findById(new IdempotencyRecordId(userId, key.value()))
                .orElseThrow(() -> new IllegalStateException("Idempotency key vanished after insert."));

        if (!claimed) {
            if (!record.isSameRequest(requestHash)) {
                throw new IdempotencyKeyReusedException();
            }
            return new IdempotentResult<>(jsonMapper.readValue(record.getResponseBody(), responseType), true);
        }

        T response = action.get();
        record.complete(jsonMapper.writeValueAsString(response));
        return new IdempotentResult<>(response, false);
    }

    private String fingerprint(String operation, Object request) {
        String canonical = operation + "\n" + jsonMapper.writeValueAsString(request);
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is required by every Java platform.", ex);
        }
    }
}
