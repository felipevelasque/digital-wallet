package com.felipevelasque.wallet.auth.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class PasswordEncoderConfig {

    /**
     * Spring Security's recommended encoder. It hashes with BCrypt today and stores the
     * algorithm as a prefix: {@code {bcrypt}$2a$10$...}.
     *
     * <p>The prefix lets us switch to a stronger algorithm (e.g. Argon2) in the future
     * while old hashes keep working: each hash says how it must be checked.
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
