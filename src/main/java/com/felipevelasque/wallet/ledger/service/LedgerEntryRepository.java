package com.felipevelasque.wallet.ledger.service;

import com.felipevelasque.wallet.ledger.domain.LedgerEntry;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** {@code Repository}, not {@code JpaRepository}: read-only by construction, only the queries below exist. */
interface LedgerEntryRepository extends Repository<LedgerEntry, Long> {

    @Query("""
            select e from LedgerEntry e join fetch e.transaction
            where e.accountId = :accountId
            order by e.createdAt desc, e.id desc""")
    List<LedgerEntry> findLatest(@Param("accountId") UUID accountId, Limit limit);

    /**
     * Row-value comparison, not {@code a < x or (a = x and b < y)}: PostgreSQL turns it into an
     * index range on {@code idx_ledger_entries_account_created} instead of filtering rows (ADR 21).
     */
    @Query("""
            select e from LedgerEntry e join fetch e.transaction
            where e.accountId = :accountId and (e.createdAt, e.id) < (:createdAt, :entryId)
            order by e.createdAt desc, e.id desc""")
    List<LedgerEntry> findBefore(@Param("accountId") UUID accountId, @Param("createdAt") Instant createdAt,
            @Param("entryId") long entryId, Limit limit);
}
