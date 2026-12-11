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
 * JWT settings, bound from {@code app.security.jwt.*} in application.yml.
 *
 * <p>The secret is never hard-coded: it comes from the {@code JWT_SECRET} environment
 * variable. If it is missing or too short, the application refuses to start (fail fast)
 * instead of running with a weak key.
 *
 * @param secret     Base64-encoded HMAC key, at least 256 bits (32 bytes) as required by HS256
 * @param expiration how long a token is valid
 * @param issuer     who issued the token; tokens from any other issuer are rejected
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
