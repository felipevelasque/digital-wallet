package com.felipevelasque.wallet.outbox.service;

import com.felipevelasque.wallet.outbox.domain.OutboxEvent;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    /**
     * {@code SKIP LOCKED}: two relays (two API instances) take different events instead of waiting
     * for each other or publishing the same one twice.
     */
    @Query(value = """
            select * from outbox_events
            where published_at is null
            order by occurred_at, id
            limit :limit
            for update skip locked""", nativeQuery = true)
    List<OutboxEvent> lockPending(@Param("limit") int limit);

    @Query("select count(e) from OutboxEvent e where e.publishedAt is null")
    long countPending();

    @Query("select min(e.occurredAt) from OutboxEvent e where e.publishedAt is null")
    Optional<Instant> oldestPendingOccurredAt();
}
