package com.felipevelasque.wallet;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Application entry point.
 *
 * <p>{@code @SpringBootApplication} enables auto-configuration and makes Spring scan
 * this package and its subpackages for components (controllers, services...). That is
 * why this class lives at the root package: {@code com.felipevelasque.wallet}.
 */
@SpringBootApplication
public class WalletApplication {

    public static void main(String[] args) {
        SpringApplication.run(WalletApplication.class, args);
    }
}
