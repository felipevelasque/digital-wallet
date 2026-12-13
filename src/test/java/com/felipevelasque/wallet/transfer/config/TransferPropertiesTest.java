package com.felipevelasque.wallet.transfer.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class TransferPropertiesTest {

    private final TransferProperties properties =
            new TransferProperties(new BigDecimal("10000.00"), ZoneId.of("America/Sao_Paulo"));

    @Test
    void dayTurnsAtMidnightInSaoPauloNotInUtc() {
        // 23:59 in São Paulo is already the next day in UTC.
        assertThat(properties.dayOf(Instant.parse("2026-12-13T02:59:59Z"))).isEqualTo(LocalDate.of(2026, 12, 12));
        assertThat(properties.dayOf(Instant.parse("2026-12-13T03:00:00Z"))).isEqualTo(LocalDate.of(2026, 12, 13));
    }
}
