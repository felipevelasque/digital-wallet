package com.felipevelasque.wallet.transfer.config;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param dailyLimit how much one account may send per calendar day
 * @param zone       where the day starts: in UTC it would turn at 21:00 in Brazil (ADR 29)
 */
@Validated
@ConfigurationProperties("app.transfer")
public record TransferProperties(@NotNull @Positive BigDecimal dailyLimit, @NotNull ZoneId zone) {

    public LocalDate dayOf(Instant instant) {
        return LocalDate.ofInstant(instant, zone);
    }
}
