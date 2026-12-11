package com.felipevelasque.wallet;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Shared configuration for integration tests.
 *
 * <p>Starts a real PostgreSQL in a Docker container. {@code @ServiceConnection} makes
 * Spring use this container's URL, username and password instead of the values in
 * application.yml, with no manual wiring.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        // Same image as docker-compose: tests run against the same database we ship with.
        return new PostgreSQLContainer("postgres:17-alpine");
    }
}
