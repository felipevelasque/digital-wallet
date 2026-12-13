package com.felipevelasque.wallet.ledger.domain;

public enum LedgerTransactionType {

    /** SYSTEM → user account. */
    DEPOSIT,

    TRANSFER,

    /** Payee → payer: undoes a transfer with a new transaction, never by editing the original. */
    REVERSAL
}
