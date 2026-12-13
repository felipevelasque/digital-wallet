package com.felipevelasque.wallet.transfer.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.time.LocalDate;
import java.util.UUID;

@Embeddable
public record DailyTransferUsageId(
        @Column(name = "account_id", nullable = false) UUID accountId,
        @Column(name = "usage_date", nullable = false) LocalDate usageDate) implements Serializable {
}
