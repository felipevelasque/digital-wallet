package com.felipevelasque.wallet.ledger.service;

import com.felipevelasque.wallet.ledger.domain.LedgerTransaction;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Package-private on purpose: only {@link LedgerService}, in this same package, can write to
 * the ledger. Any other class that tries to inject it does not compile.
 */
interface LedgerTransactionRepository extends JpaRepository<LedgerTransaction, UUID> {
}
