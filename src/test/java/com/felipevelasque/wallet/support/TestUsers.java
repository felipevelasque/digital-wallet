package com.felipevelasque.wallet.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Creates users through the real API, so integration tests read like a client using it. */
public final class TestUsers {

    public static final String PASSWORD = "secret123";

    private TestUsers() {
    }

    /** A registered and logged-in user. */
    public record TestUser(UUID userId, UUID accountId, String email, String accessToken) {

        public String bearer() {
            return "Bearer " + accessToken;
        }
    }

    public static TestUser customer(MockMvcTester mvc) {
        return customer(mvc, TestDocuments.randomCpf());
    }

    /** A customer with a known CPF, for tests that look users up by document. */
    public static TestUser customer(MockMvcTester mvc, String cpf) {
        return registerAndLogin(mvc, cpf, "CUSTOMER");
    }

    public static TestUser merchant(MockMvcTester mvc) {
        return registerAndLogin(mvc, TestDocuments.randomCnpj(), "MERCHANT");
    }

    public static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@test.com";
    }

    private static TestUser registerAndLogin(MockMvcTester mvc, String document, String type) {
        String email = uniqueEmail();
        MvcTestResult registered = mvc.post().uri("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "Test User", "document": "%s", "email": "%s", "password": "%s", "type": "%s"}
                        """.formatted(document, email, PASSWORD, type))
                .exchange();
        assertThat(registered).hasStatus(HttpStatus.CREATED);
        String registerBody = body(registered);

        return new TestUser(
                UUID.fromString(JsonPath.read(registerBody, "$.userId")),
                UUID.fromString(JsonPath.read(registerBody, "$.accountId")),
                email,
                login(mvc, email, PASSWORD));
    }

    public static String login(MockMvcTester mvc, String email, String password) {
        MvcTestResult result = mvc.post().uri("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "%s", "password": "%s"}
                        """.formatted(email, password))
                .exchange();
        assertThat(result).hasStatus(HttpStatus.OK);
        return JsonPath.read(body(result), "$.accessToken");
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
