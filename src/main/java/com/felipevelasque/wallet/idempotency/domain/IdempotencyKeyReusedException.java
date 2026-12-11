package com.felipevelasque.wallet.idempotency.domain;

import com.felipevelasque.wallet.common.exception.BusinessRuleException;

public class IdempotencyKeyReusedException extends BusinessRuleException {

    public IdempotencyKeyReusedException() {
        super("IDEMPOTENCY_KEY_REUSED", "This Idempotency-Key was already used with a different request.");
    }
}
