package com.felipevelasque.wallet.account.repository;

import com.felipevelasque.wallet.account.domain.Account;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    /** Without a timeout, one stuck transaction would pile up requests, each holding a pool connection (ADR 18). */
    String LOCK_TIMEOUT_MILLIS = "3000";

    Optional<Account> findByUserId(UUID userId);

    /**
     * Callers pass ids to the ledger instead of entities: if the account were already in the
     * persistence context, a later {@code SELECT ... FOR UPDATE} would lock the row but Hibernate
     * would keep the stale balance it had in memory.
     */
    @Query("select a.id from Account a where a.userId = :userId")
    Optional<UUID> findIdByUserId(@Param("userId") UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = LOCK_TIMEOUT_MILLIS))
    @Query("select a from Account a where a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") UUID id);

    /**
     * No read and no {@code FOR UPDATE}: SYSTEM needs no balance check. Run it last, so the row
     * lock every deposit needs is held only until commit (ADR 16).
     */
    @Modifying(flushAutomatically = true)
    @Query("""
            update Account a set a.balance = a.balance + :delta
            where a.id = :id and a.type = com.felipevelasque.wallet.account.domain.AccountType.SYSTEM""")
    int addToSystemBalance(@Param("id") UUID id, @Param("delta") BigDecimal delta);
}
