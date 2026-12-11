package com.felipevelasque.wallet.idempotency;

import com.felipevelasque.wallet.idempotency.service.IdempotentResult;
import org.springframework.http.HttpHeaders;

public final class IdempotencyHeaders {

    /** Same header name as Stripe's API, so clients can tell a replay from a fresh execution. */
    public static final String REPLAYED = "Idempotent-Replayed";

    private IdempotencyHeaders() {
    }

    public static HttpHeaders of(IdempotentResult<?> result) {
        HttpHeaders headers = new HttpHeaders();
        if (result.replayed()) {
            headers.set(REPLAYED, "true");
        }
        return headers;
    }
}
