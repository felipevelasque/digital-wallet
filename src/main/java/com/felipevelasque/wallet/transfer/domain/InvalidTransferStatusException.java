package com.felipevelasque.wallet.transfer.domain;

import com.felipevelasque.wallet.common.exception.ConflictException;

public class InvalidTransferStatusException extends ConflictException {

    public InvalidTransferStatusException(TransferStatus current, TransferStatus requested) {
        super("INVALID_TRANSFER_STATUS",
                "A %s transfer cannot become %s.".formatted(current, requested));
    }
}
