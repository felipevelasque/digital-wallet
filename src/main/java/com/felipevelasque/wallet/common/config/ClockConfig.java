package com.felipevelasque.wallet.common.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The current time as an injectable dependency. Code that asks the {@code Clock} instead of
 * calling {@code Instant.now()} directly can be tested with a fixed or shifted time
 * (e.g. to produce an already-expired token).
 */
@Configuration
public class ClockConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
