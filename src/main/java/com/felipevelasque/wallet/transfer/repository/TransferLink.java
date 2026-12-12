package com.felipevelasque.wallet.transfer.repository;

import java.util.UUID;

public record TransferLink(UUID ledgerTransactionId, UUID transferId) {
}
