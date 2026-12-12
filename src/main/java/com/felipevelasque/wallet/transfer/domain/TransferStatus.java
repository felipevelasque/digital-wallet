package com.felipevelasque.wallet.transfer.domain;

import java.util.Set;

public enum TransferStatus {

    PENDING,
    AUTHORIZED,
    COMPLETED,
    FAILED,
    REVERSED;

    public boolean canMoveTo(TransferStatus next) {
        return switch (this) {
            case PENDING -> Set.of(AUTHORIZED, FAILED).contains(next);
            case AUTHORIZED -> Set.of(COMPLETED, FAILED).contains(next);
            case COMPLETED -> next == REVERSED;
            case FAILED, REVERSED -> false;
        };
    }
}
