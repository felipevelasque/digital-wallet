package com.felipevelasque.wallet.transfer.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class DailyTransferUsageTest {

    private static final BigDecimal LIMIT = new BigDecimal("100.00");

    @Test
    void consumesUpToTheLimitExactly() {
        DailyTransferUsage usage = new DailyTransferUsage();

        usage.consume(new BigDecimal("60.00"), LIMIT);
        usage.consume(new BigDecimal("40.00"), LIMIT);

        assertThat(usage.getAmountUsed()).isEqualByComparingTo("100.00");
        assertThat(usage.remaining(LIMIT)).isEqualByComparingTo("0.00");
    }

    @Test
    void refusesOneCentOverAndKeepsTheUsage() {
        DailyTransferUsage usage = new DailyTransferUsage();
        usage.consume(new BigDecimal("99.99"), LIMIT);

        assertThatThrownBy(() -> usage.consume(new BigDecimal("0.02"), LIMIT))
                .isInstanceOf(DailyLimitExceededException.class)
                .hasMessage("Daily transfer limit exceeded: 0.01 left for today.")
                .extracting("code").isEqualTo("DAILY_LIMIT_EXCEEDED");
        assertThat(usage.getAmountUsed()).isEqualByComparingTo("99.99");
    }

    @Test
    void remainingIsNeverNegativeIfTheLimitWasLowered() {
        DailyTransferUsage usage = new DailyTransferUsage();
        usage.consume(new BigDecimal("80.00"), LIMIT);

        assertThat(usage.remaining(new BigDecimal("50.00"))).isEqualByComparingTo("0.00");
    }

    @Test
    void rejectsNonPositiveAmounts() {
        DailyTransferUsage usage = new DailyTransferUsage();

        assertThatThrownBy(() -> usage.consume(BigDecimal.ZERO, LIMIT)).isInstanceOf(IllegalArgumentException.class);
    }
}
