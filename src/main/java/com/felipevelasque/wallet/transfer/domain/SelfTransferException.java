package com.felipevelasque.wallet.transfer.domain;

import com.felipevelasque.wallet.common.exception.BusinessRuleException;

public class SelfTransferException extends BusinessRuleException {

    public SelfTransferException() {
        super("SELF_TRANSFER", "You cannot transfer to yourself.");
    }
}
