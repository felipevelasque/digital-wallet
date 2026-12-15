package com.felipevelasque.wallet.transfer.service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Counted and logged only after commit: a transfer rolled back at commit time never happened (ADR 35).
 * Ids only in the log, never amounts, names or documents (ADR 33).
 */
@Component
class TransferOutcomes {

    static final String METRIC = "wallet.transfers";

    private static final Logger log = LoggerFactory.getLogger(TransferOutcomes.class);

    private final Counter completed;
    private final Counter reversed;

    TransferOutcomes(MeterRegistry registry) {
        this.completed = counter(registry, "completed");
        this.reversed = counter(registry, "reversed");
    }

    void completed(UUID transferId) {
        afterCommit(() -> {
            completed.increment();
            log.info("Transfer {} completed", transferId);
        });
    }

    void reversed(UUID transferId) {
        afterCommit(() -> {
            reversed.increment();
            log.info("Transfer {} reversed", transferId);
        });
    }

    private static Counter counter(MeterRegistry registry, String outcome) {
        return Counter.builder(METRIC)
                .description("Transfers by final outcome")
                .tag("outcome", outcome)
                .register(registry);
    }

    private static void afterCommit(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}
