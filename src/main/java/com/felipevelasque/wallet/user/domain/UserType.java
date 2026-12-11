package com.felipevelasque.wallet.user.domain;

/** What a user can do in the wallet. */
public enum UserType {

    /** A person (CPF). Sends and receives money. */
    CUSTOMER,

    /** A business (CNPJ). Only receives money. */
    MERCHANT
}
