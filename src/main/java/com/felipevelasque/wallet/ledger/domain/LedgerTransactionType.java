package com.felipevelasque.wallet.ledger.domain;

public enum LedgerTransactionType {

    /** Money entering the wallet: SYSTEM account → user account. */
    DEPOSIT,

    /** Money moving between two users (step 7). */
    TRANSFER
}
