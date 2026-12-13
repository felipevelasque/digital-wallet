package com.felipevelasque.wallet.outbox.config;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param interval    pause between two relay runs
 * @param batchSize   events locked and published per database transaction
 * @param sendTimeout how long to wait for Kafka to acknowledge a batch; the row locks are held meanwhile
 */
@Validated
@ConfigurationProperties("app.outbox.relay")
public record OutboxProperties(@NotNull Duration interval, @Positive int batchSize, @NotNull Duration sendTimeout) {
}
