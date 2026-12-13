package com.felipevelasque.wallet.transfer.repository;

import com.felipevelasque.wallet.account.repository.AccountRepository;
import com.felipevelasque.wallet.transfer.domain.DailyTransferUsage;
import com.felipevelasque.wallet.transfer.domain.DailyTransferUsageId;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

public interface DailyTransferUsageRepository extends JpaRepository<DailyTransferUsage, DailyTransferUsageId> {

    /** The first transfer of the day creates the row; a concurrent one waits for it, then does nothing. */
    @Modifying
    @Query(value = """
            insert into daily_transfer_usage (account_id, usage_date, amount_used)
            values (:accountId, :usageDate, 0)
            on conflict do nothing""", nativeQuery = true)
    int insertIfAbsent(@Param("accountId") UUID accountId, @Param("usageDate") LocalDate usageDate);

    /** Must be the first read of the row in the transaction, or the stale amount would be checked (ADR 29). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = AccountRepository.LOCK_TIMEOUT_MILLIS))
    @Query("select u from DailyTransferUsage u where u.id = :id")
    Optional<DailyTransferUsage> findByIdForUpdate(@Param("id") DailyTransferUsageId id);
}
