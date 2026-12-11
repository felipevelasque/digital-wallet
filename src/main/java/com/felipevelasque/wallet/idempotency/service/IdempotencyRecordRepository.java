package com.felipevelasque.wallet.idempotency.service;

import com.felipevelasque.wallet.idempotency.domain.IdempotencyRecord;
import com.felipevelasque.wallet.idempotency.domain.IdempotencyRecordId;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, IdempotencyRecordId> {

    /**
     * Claims the key: 1 if this transaction now owns it, 0 if it was already used. If another
     * transaction holds it uncommitted, PostgreSQL makes this statement wait for that one to finish.
     */
    @Modifying
    @Query(value = """
            insert into idempotency_keys (user_id, idempotency_key, request_hash, created_at)
            values (:userId, :key, :requestHash, :createdAt)
            on conflict do nothing""", nativeQuery = true)
    int insertIfAbsent(@Param("userId") UUID userId, @Param("key") String key,
            @Param("requestHash") String requestHash, @Param("createdAt") Instant createdAt);
}
