package com.felipevelasque.wallet.account.domain;

import com.felipevelasque.wallet.common.exception.BusinessRuleException;

public class InsufficientBalanceException extends BusinessRuleException {

    public InsufficientBalanceException() {
        super("INSUFFICIENT_BALANCE", "Insufficient balance.");
    }
}
