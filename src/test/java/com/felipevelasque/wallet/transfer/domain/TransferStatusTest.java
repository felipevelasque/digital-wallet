package com.felipevelasque.wallet.transfer.domain;

import static com.felipevelasque.wallet.transfer.domain.TransferStatus.AUTHORIZED;
import static com.felipevelasque.wallet.transfer.domain.TransferStatus.COMPLETED;
import static com.felipevelasque.wallet.transfer.domain.TransferStatus.FAILED;
import static com.felipevelasque.wallet.transfer.domain.TransferStatus.PENDING;
import static com.felipevelasque.wallet.transfer.domain.TransferStatus.REVERSED;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TransferStatusTest {

    /** The whole machine in one place: any change to it must change this table. */
    private static final Map<TransferStatus, Set<TransferStatus>> ALLOWED = Map.of(
            PENDING, EnumSet.of(AUTHORIZED, FAILED),
            AUTHORIZED, EnumSet.of(COMPLETED, FAILED),
            COMPLETED, EnumSet.of(REVERSED),
            FAILED, EnumSet.noneOf(TransferStatus.class),
            REVERSED, EnumSet.noneOf(TransferStatus.class));

    @Test
    void onlyTheDocumentedTransitionsAreAllowed() {
        for (TransferStatus from : TransferStatus.values()) {
            for (TransferStatus to : TransferStatus.values()) {
                assertThat(from.canMoveTo(to))
                        .as("%s -> %s", from, to)
                        .isEqualTo(ALLOWED.get(from).contains(to));
            }
        }
    }
}
