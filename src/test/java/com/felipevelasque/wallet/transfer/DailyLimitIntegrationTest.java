package com.felipevelasque.wallet.transfer;

import static org.assertj.core.api.Assertions.assertThat;

import com.felipevelasque.wallet.support.IntegrationTest;
import com.felipevelasque.wallet.support.TestUsers;
import com.felipevelasque.wallet.support.TestUsers.TestUser;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The limit is 10,000.00 per day (application.yml); deposits go up to 10,000.00 each. */
@IntegrationTest
class DailyLimitIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void sendingExactlyTheLimitWorksAndOneCentMoreIsRefused() {
        TestUser payer = customerWith("10000.00", "10000.00");
        TestUser payee = TestUsers.customer(mvc);

        assertThat(transfer(payer, payee, "6000.00")).hasStatus(HttpStatus.CREATED);
        assertThat(transfer(payer, payee, "4000.00")).hasStatus(HttpStatus.CREATED);
        MvcTestResult refused = transfer(payer, payee, "0.01");

        assertProblem(refused, HttpStatus.UNPROCESSABLE_CONTENT, "DAILY_LIMIT_EXCEEDED");
        assertThat(refused).bodyJson().extractingPath("$.detail")
                .isEqualTo("Daily transfer limit exceeded: 0.00 left for today.");
        assertThat(balanceOf(payer)).isEqualByComparingTo("10000.00");
    }

    @Test
    void dailyLimitShowsUsedAndRemaining() {
        TestUser payer = customerWith("1000.00");
        TestUser payee = TestUsers.customer(mvc);
        transfer(payer, payee, "250.50");

        MvcTestResult result = dailyLimit(payer);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.date")
                .isEqualTo(LocalDate.now(ZoneId.of("America/Sao_Paulo")).toString());
        assertThat(result).bodyJson().extractingPath("$.limit").isEqualTo(10000.0);
        assertThat(result).bodyJson().extractingPath("$.used").isEqualTo(250.5);
        assertThat(result).bodyJson().extractingPath("$.remaining").isEqualTo(9749.5);
    }

    @Test
    void userWhoSentNothingHasTheWholeLimit() {
        MvcTestResult result = dailyLimit(TestUsers.customer(mvc));

        assertThat(result).bodyJson().extractingPath("$.used").isEqualTo(0.0);
        assertThat(result).bodyJson().extractingPath("$.remaining").isEqualTo(10000.0);
    }

    @Test
    void refusedTransferDoesNotConsumeTheLimit() {
        TestUser payer = customerWith("10.00");
        TestUser payee = TestUsers.customer(mvc);

        assertProblem(transfer(payer, payee, "50.00"), HttpStatus.UNPROCESSABLE_CONTENT, "INSUFFICIENT_BALANCE");

        assertThat(dailyLimit(payer)).bodyJson().extractingPath("$.used").isEqualTo(0.0);
    }

    @Test
    void receivingAndReversingDoNotChangeLimits() {
        TestUser payer = customerWith("100.00");
        TestUser payee = TestUsers.customer(mvc);
        String id = JsonPath.read(body(transfer(payer, payee, "100.00")), "$.id");

        MvcTestResult reversal = mvc.post().uri("/api/v1/transfers/{id}/reversal", id)
                .header(HttpHeaders.AUTHORIZATION, payee.bearer())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .exchange();

        assertThat(reversal).hasStatus(HttpStatus.OK);
        assertThat(dailyLimit(payer)).bodyJson().extractingPath("$.used").isEqualTo(100.0);
        assertThat(dailyLimit(payee)).bodyJson().extractingPath("$.used").isEqualTo(0.0);
    }

    @Test
    void dailyLimitRequiresAToken() {
        assertThat(mvc.get().uri("/api/v1/transfers/daily-limit").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    // ----- helpers -----

    private TestUser customerWith(String... deposits) {
        TestUser user = TestUsers.customer(mvc);
        for (String amount : deposits) {
            MvcTestResult deposit = mvc.post().uri("/api/v1/deposits")
                    .header(HttpHeaders.AUTHORIZATION, user.bearer())
                    .header("Idempotency-Key", UUID.randomUUID().toString())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"amount": %s}""".formatted(amount))
                    .exchange();
            assertThat(deposit).hasStatus(HttpStatus.CREATED);
        }
        return user;
    }

    private MvcTestResult transfer(TestUser payer, TestUser payee, String amount) {
        return mvc.post().uri("/api/v1/transfers")
                .header(HttpHeaders.AUTHORIZATION, payer.bearer())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"payee": "%s", "amount": %s}""".formatted(payee.email(), amount))
                .exchange();
    }

    private MvcTestResult dailyLimit(TestUser user) {
        return mvc.get().uri("/api/v1/transfers/daily-limit")
                .header(HttpHeaders.AUTHORIZATION, user.bearer())
                .exchange();
    }

    private static void assertProblem(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo(code);
    }

    private BigDecimal balanceOf(TestUser user) {
        return jdbc.queryForObject("select balance from accounts where id = ?", BigDecimal.class, user.accountId());
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
