package com.felipevelasque.wallet.idempotency.service;

public record IdempotentResult<T>(T response, boolean replayed) {
}
