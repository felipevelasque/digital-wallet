package com.felipevelasque.wallet.observability;

import static com.felipevelasque.wallet.support.TestMoney.customerWith;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.felipevelasque.wallet.support.IntegrationTest;
import com.felipevelasque.wallet.support.TestDocuments;
import com.felipevelasque.wallet.support.TestUsers;
import com.felipevelasque.wallet.support.TestUsers.TestUser;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** LGPD: the flows that handle personal data and secrets leave none of them in the log (ADR 33). */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class SensitiveDataLoggingIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Test
    void registrationLoginTransferAndErrorsLogNoPersonalDataOrSecrets(CapturedOutput output) {
        String cpf = TestDocuments.randomCpf();
        TestUser payee = TestUsers.customer(mvc, cpf);
        TestUser payer = customerWith(mvc, "100.00");

        assertThat(mvc.post().uri("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "%s", "password": "wrong-password-42"}""".formatted(payer.email()))
                .exchange()).hasStatus(HttpStatus.UNAUTHORIZED);

        assertThat(mvc.post().uri("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "", "document": "%s", "email": "%s", "password": "x", "type": "CUSTOMER"}"""
                        .formatted(cpf, payee.email()))
                .exchange()).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(mvc.post().uri("/api/v1/transfers")
                .header(HttpHeaders.AUTHORIZATION, payer.bearer())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"payee": "%s", "amount": 10.00}""".formatted(cpf))
                .exchange()).hasStatus(HttpStatus.CREATED);

        // The consumer logs on another thread; wait for it so its line is checked too.
        await().atMost(Duration.ofSeconds(15)).until(() -> output.getAll().contains("created for event"));

        assertThat(output.getAll())
                .doesNotContain(cpf)
                .doesNotContain(payer.email())
                .doesNotContain(payee.email())
                .doesNotContain(TestUsers.PASSWORD)
                .doesNotContain("wrong-password-42")
                .doesNotContain(payer.accessToken())
                .doesNotContain(payee.accessToken());
    }
}
