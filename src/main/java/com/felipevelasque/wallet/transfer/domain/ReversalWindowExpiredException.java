package com.felipevelasque.wallet.transfer.domain;

import com.felipevelasque.wallet.common.exception.BusinessRuleException;

public class ReversalWindowExpiredException extends BusinessRuleException {

    public ReversalWindowExpiredException() {
        super("REVERSAL_WINDOW_EXPIRED", "A transfer can be reversed up to %d days after it was made."
                .formatted(Transfer.REVERSAL_WINDOW.toDays()));
    }
}
