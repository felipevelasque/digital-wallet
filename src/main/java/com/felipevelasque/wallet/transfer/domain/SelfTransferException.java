package com.felipevelasque.wallet.transfer.domain;

import com.felipevelasque.wallet.common.exception.BusinessRuleException;

/** The payer and the payee are the same user. Mapped to 422. */
public class SelfTransferException extends BusinessRuleException {

    public SelfTransferException() {
        super("SELF_TRANSFER", "You cannot transfer to yourself.");
    }
}
