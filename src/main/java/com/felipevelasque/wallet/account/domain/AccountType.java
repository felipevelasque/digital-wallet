package com.felipevelasque.wallet.account.domain;

public enum AccountType {

    /** Belongs to a user. Its balance can never be negative. */
    USER,

    /** Represents the world outside the wallet (deposits come from here). Can be negative. */
    SYSTEM
}
