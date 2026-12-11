package com.felipevelasque.wallet.auth.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class JwtPropertiesTest {

    @Test
    void acceptsA256BitKey() {
        String secret = Base64.getEncoder().encodeToString(new byte[32]);

        assertThat(properties(secret).signingKey().getEncoded()).hasSize(32);
    }

    @Test
    void rejectsAShortKey() {
        String secret = Base64.getEncoder().encodeToString(new byte[16]);

        assertThatThrownBy(() -> properties(secret).signingKey())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 256 bits");
    }

    @Test
    void rejectsAKeyThatIsNotBase64() {
        assertThatThrownBy(() -> properties("not base64 !!!").signingKey())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Base64");
    }

    private static JwtProperties properties(String secret) {
        return new JwtProperties(secret, Duration.ofHours(1), "digital-wallet");
    }
}
