package com.felipevelasque.wallet.ledger.service;

import com.felipevelasque.wallet.ledger.domain.LedgerTransaction;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Package-private: only {@link LedgerService} can write to the ledger; anything else does not compile. */
interface LedgerTransactionRepository extends JpaRepository<LedgerTransaction, UUID> {
}
