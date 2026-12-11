package com.felipevelasque.wallet.user.domain;

public enum UserType {

    /** CPF. Sends and receives. */
    CUSTOMER,

    /** CNPJ. Only receives. */
    MERCHANT
}
