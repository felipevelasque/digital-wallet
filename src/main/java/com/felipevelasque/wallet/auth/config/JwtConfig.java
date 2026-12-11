package com.felipevelasque.wallet.auth.config;

import javax.crypto.SecretKey;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Creates the objects that sign (encoder) and verify (decoder) tokens with the same
 * HMAC-SHA256 key. We use Spring Security's own JWT support instead of writing a JWT
 * filter by hand, which is where security bugs usually hide.
 */
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtConfig {

    @Bean
    JwtEncoder jwtEncoder(JwtProperties properties) {
        return NimbusJwtEncoder.withSecretKey(properties.signingKey()).build();
    }

    /**
     * Checks the signature, the algorithm (only HS256 is accepted), the expiration
     * ({@code exp}, with a small clock skew) and the issuer ({@code iss}).
     */
    @Bean
    JwtDecoder jwtDecoder(JwtProperties properties) {
        SecretKey key = properties.signingKey();
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.issuer()));
        return decoder;
    }
}
