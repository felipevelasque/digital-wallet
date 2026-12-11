package com.felipevelasque.wallet.account.domain;

import com.felipevelasque.wallet.common.exception.BusinessRuleException;

/** The account does not hold enough money for the operation. Mapped to 422. */
public class InsufficientBalanceException extends BusinessRuleException {

    public InsufficientBalanceException() {
        super("INSUFFICIENT_BALANCE", "Insufficient balance.");
    }
}
