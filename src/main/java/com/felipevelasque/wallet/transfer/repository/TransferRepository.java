package com.felipevelasque.wallet.transfer.repository;

import com.felipevelasque.wallet.transfer.domain.Transfer;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TransferRepository extends JpaRepository<Transfer, UUID> {

    /** One query per statement page, not one per entry. */
    @Query("""
            select new com.felipevelasque.wallet.transfer.repository.TransferLink(t.ledgerTransactionId, t.id)
            from Transfer t where t.ledgerTransactionId in :ledgerTransactionIds""")
    List<TransferLink> findLinks(@Param("ledgerTransactionIds") Collection<UUID> ledgerTransactionIds);
}
