package com.felipevelasque.wallet.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.felipevelasque.wallet.support.IntegrationTest;
import com.felipevelasque.wallet.support.TestDocuments;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The whole flow through HTTP, down to the real PostgreSQL. */
@IntegrationTest
class RegistrationIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void registersCustomerWithEmptyAccount() {
        String email = uniqueEmail();

        MvcTestResult result = register("Ana Souza", TestDocuments.randomCpf(), email, "CUSTOMER");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.email").isEqualTo(email);
        assertThat(result).bodyJson().extractingPath("$.type").isEqualTo("CUSTOMER");
        assertThat(result).bodyText().doesNotContain("password").doesNotContain("bcrypt");

        Map<String, Object> row = jdbc.queryForMap("""
                select u.password_hash, a.balance, a.type
                from users u join accounts a on a.user_id = u.id
                where u.email = ?""", email);
        assertThat((String) row.get("password_hash")).startsWith("{bcrypt}$2a$");
        assertThat((BigDecimal) row.get("balance")).isEqualByComparingTo("0.00");
        assertThat(row.get("type")).isEqualTo("USER");
    }

    @Test
    void registersMerchantWithCnpj() {
        MvcTestResult result = register("Padaria", TestDocuments.randomCnpj(), uniqueEmail(), "MERCHANT");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.type").isEqualTo("MERCHANT");
    }

    @Test
    void duplicateEmailIsRejectedIgnoringCase() {
        String email = uniqueEmail();
        register("Ana", TestDocuments.randomCpf(), email, "CUSTOMER");

        MvcTestResult result = register("Other Ana", TestDocuments.randomCpf(), email.toUpperCase(), "CUSTOMER");

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("EMAIL_ALREADY_REGISTERED");
    }

    @Test
    void duplicateDocumentIsRejected() {
        String cpf = TestDocuments.randomCpf();
        register("Ana", cpf, uniqueEmail(), "CUSTOMER");

        MvcTestResult result = register("Ana again", cpf, uniqueEmail(), "CUSTOMER");

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("DOCUMENT_ALREADY_REGISTERED");
    }

    @Test
    void invalidCpfIsRejected() {
        MvcTestResult result = register("Ana", "529.982.247-24", uniqueEmail(), "CUSTOMER");

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_DOCUMENT");
    }

    @Test
    void missingFieldsAreRejected() {
        MvcTestResult result = mvc.post().uri("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "Ana", "email": "not-an-email", "password": "short"}
                        """)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("VALIDATION_ERROR");
        assertThat(result).bodyJson().extractingPath("$.errors[*].field")
                .asArray().containsExactlyInAnyOrder("document", "email", "password", "type");
    }

    private MvcTestResult register(String name, String document, String email, String type) {
        return mvc.post().uri("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "%s", "document": "%s", "email": "%s", "password": "secret123", "type": "%s"}
                        """.formatted(name, document, email, type))
                .exchange();
    }

    private static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@test.com";
    }
}
