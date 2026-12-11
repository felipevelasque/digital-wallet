package com.felipevelasque.wallet.auth.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * A missing or short secret stops the application at startup instead of running with a weak key
 * (ADR 14).
 *
 * @param secret Base64-encoded HMAC key, at least 256 bits as HS256 requires
 */
@Validated
@ConfigurationProperties("app.security.jwt")
public record JwtProperties(
        @NotBlank(message = "JWT_SECRET must be set") String secret,
        @NotNull Duration expiration,
        @NotBlank String issuer) {

    private static final int MIN_KEY_BYTES = 32;

    public SecretKey signingKey() {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(secret);
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("JWT_SECRET must be Base64-encoded", ex);
        }
        if (bytes.length < MIN_KEY_BYTES) {
            throw new IllegalStateException("JWT_SECRET must have at least 256 bits (32 bytes)");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }
}
