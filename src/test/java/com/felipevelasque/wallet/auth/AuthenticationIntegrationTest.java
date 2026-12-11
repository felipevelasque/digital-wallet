package com.felipevelasque.wallet.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.felipevelasque.wallet.support.IntegrationTest;
import com.felipevelasque.wallet.support.TestUsers;
import com.felipevelasque.wallet.support.TestUsers.TestUser;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@IntegrationTest
class AuthenticationIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JwtEncoder jwtEncoder;

    @Test
    void loginReturnsBearerTokenThatOpensProtectedRoutes() {
        TestUser user = TestUsers.customer(mvc);

        MvcTestResult account = mvc.get().uri("/api/v1/accounts/me")
                .header(HttpHeaders.AUTHORIZATION, user.bearer())
                .exchange();

        assertThat(account).hasStatus(HttpStatus.OK);
        assertThat(account).bodyJson().extractingPath("$.accountId").isEqualTo(user.accountId().toString());
        assertThat(account).bodyJson().extractingPath("$.balance").isEqualTo(0.0);
    }

    @Test
    void loginResponseFollowsOAuthShape() {
        TestUser user = TestUsers.customer(mvc);

        MvcTestResult result = login(user.email(), TestUsers.PASSWORD);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.tokenType").isEqualTo("Bearer");
        assertThat(result).bodyJson().extractingPath("$.expiresIn").isEqualTo(3600);
    }

    @Test
    void loginIgnoresEmailCase() {
        TestUser user = TestUsers.customer(mvc);

        assertThat(login(user.email().toUpperCase(), TestUsers.PASSWORD)).hasStatus(HttpStatus.OK);
    }

    @Test
    void wrongPasswordAndUnknownEmailGetTheSameAnswer() {
        TestUser user = TestUsers.customer(mvc);

        MvcTestResult wrongPassword = login(user.email(), "wrong-password");
        MvcTestResult unknownEmail = login(TestUsers.uniqueEmail(), "whatever123");

        for (MvcTestResult result : List.of(wrongPassword, unknownEmail)) {
            assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_CREDENTIALS");
            assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("Invalid e-mail or password.");
        }
    }

    @Test
    void protectedRouteWithoutTokenReturns401ProblemDetails() {
        MvcTestResult result = mvc.get().uri("/api/v1/accounts/me").exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).hasHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
    }

    @Test
    void tamperedTokenIsRejected() {
        TestUser user = TestUsers.customer(mvc);
        String token = user.accessToken();
        // First character of the signature: all its bits count. The last one has 2 padding bits
        // (256 bits in 43 Base64URL chars), so changing it can leave the signature intact.
        int signatureStart = token.lastIndexOf('.') + 1;
        char first = token.charAt(signatureStart);
        String tampered = token.substring(0, signatureStart) + (first == 'A' ? 'B' : 'A')
                + token.substring(signatureStart + 1);

        assertThat(getAccountWith(tampered)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void expiredTokenIsRejected() {
        TestUser user = TestUsers.customer(mvc);
        Instant twoHoursAgo = Instant.now().minus(2, ChronoUnit.HOURS);

        String expired = sign(JwtClaimsSet.builder()
                .issuer("digital-wallet")
                .subject(user.userId().toString())
                .issuedAt(twoHoursAgo)
                .expiresAt(twoHoursAgo.plus(1, ChronoUnit.HOURS))
                .claim("roles", List.of("CUSTOMER"))
                .build());

        assertThat(getAccountWith(expired)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void tokenFromAnotherIssuerIsRejected() {
        TestUser user = TestUsers.customer(mvc);

        String foreign = sign(JwtClaimsSet.builder()
                .issuer("someone-else")
                .subject(user.userId().toString())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plus(1, ChronoUnit.HOURS))
                .build());

        assertThat(getAccountWith(foreign)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void healthCheckIsPublic() {
        assertThat(mvc.get().uri("/actuator/health").exchange()).hasStatus(HttpStatus.OK);
    }

    private MvcTestResult login(String email, String password) {
        return mvc.post().uri("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "%s", "password": "%s"}
                        """.formatted(email, password))
                .exchange();
    }

    private MvcTestResult getAccountWith(String token) {
        return mvc.get().uri("/api/v1/accounts/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange();
    }

    private String sign(JwtClaimsSet claims) {
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
