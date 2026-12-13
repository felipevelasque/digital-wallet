package com.felipevelasque.wallet.transfer.repository;

import com.felipevelasque.wallet.account.repository.AccountRepository;
import com.felipevelasque.wallet.transfer.domain.Transfer;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

public interface TransferRepository extends JpaRepository<Transfer, UUID> {

    /**
     * Must be the first read of the transfer in the transaction: an instance already in the
     * persistence context would keep its stale status even after the row is locked (ADR 28).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = AccountRepository.LOCK_TIMEOUT_MILLIS))
    @Query("select t from Transfer t where t.id = :id")
    Optional<Transfer> findByIdForUpdate(@Param("id") UUID id);

    /** One query per statement page, not one per entry. */
    @Query("""
            select t from Transfer t
            where t.ledgerTransactionId in :ledgerTransactionIds or t.reversalTransactionId in :ledgerTransactionIds""")
    List<Transfer> findByLedgerTransactions(@Param("ledgerTransactionIds") Collection<UUID> ledgerTransactionIds);
}
