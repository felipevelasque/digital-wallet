package com.felipevelasque.wallet.account.repository;

import com.felipevelasque.wallet.account.domain.Account;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    Optional<Account> findByUserId(UUID userId);

    /**
     * Only the id, without loading the entity. Used before the ledger locks the account:
     * if the entity were already in the persistence context, a later {@code SELECT ... FOR UPDATE}
     * would lock the row but Hibernate would keep the old (possibly stale) balance in memory.
     */
    @Query("select a.id from Account a where a.userId = :userId")
    Optional<UUID> findIdByUserId(@Param("userId") UUID userId);

    /**
     * {@code SELECT ... FOR UPDATE}: other transactions that want to change this account wait
     * until we commit. Prevents lost updates on the balance.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") UUID id);

    /**
     * Atomic {@code UPDATE accounts SET balance = balance + :delta} for the SYSTEM account, with no
     * read and no {@code SELECT ... FOR UPDATE} first (ADR 16). Pending changes are flushed before,
     * so this is the last statement of the transaction and the row lock is held only until commit.
     *
     * @return the number of rows updated (1 if the SYSTEM account exists)
     */
    @Modifying(flushAutomatically = true)
    @Query("""
            update Account a set a.balance = a.balance + :delta
            where a.id = :id and a.type = com.felipevelasque.wallet.account.domain.AccountType.SYSTEM""")
    int addToSystemBalance(@Param("id") UUID id, @Param("delta") BigDecimal delta);
}
