package com.felipevelasque.wallet.transfer.domain;

import com.felipevelasque.wallet.common.exception.ForbiddenException;

/** The payer can already see the transfer, so a 403 reveals nothing; strangers still get 404. */
public class OnlyPayeeCanReverseException extends ForbiddenException {

    public OnlyPayeeCanReverseException() {
        super("ONLY_PAYEE_CAN_REVERSE", "Only the payee can reverse a transfer.");
    }
}
