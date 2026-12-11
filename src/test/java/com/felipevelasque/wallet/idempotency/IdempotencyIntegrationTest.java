package com.felipevelasque.wallet.idempotency;

import static org.assertj.core.api.Assertions.assertThat;

import com.felipevelasque.wallet.deposit.dto.DepositRequest;
import com.felipevelasque.wallet.deposit.dto.DepositResponse;
import com.felipevelasque.wallet.deposit.service.DepositService;
import com.felipevelasque.wallet.idempotency.service.IdempotentResult;
import com.felipevelasque.wallet.support.IntegrationTest;
import com.felipevelasque.wallet.support.TestUsers;
import com.felipevelasque.wallet.support.TestUsers.TestUser;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** {@code Idempotency-Key} on deposits and transfers (ADR 20). */
@IntegrationTest
class IdempotencyIntegrationTest {

    private static final String DEPOSITS = "/api/v1/deposits";
    private static final String TRANSFERS = "/api/v1/transfers";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DepositService depositService;

    // ----- the header -----

    @Test
    void missingKeyIsRejectedAndNothingIsRecorded() {
        TestUser user = TestUsers.customer(mvc);

        MvcTestResult result = post(user, DEPOSITS, null, """
                {"amount": 10.00}""");

        assertProblem(result, HttpStatus.BAD_REQUEST, "IDEMPOTENCY_KEY_REQUIRED");
        assertThat(balanceOf(user)).isEqualByComparingTo("0.00");
    }

    @Test
    void invalidKeyIsRejected() {
        TestUser user = TestUsers.customer(mvc);

        assertProblem(post(user, DEPOSITS, "k".repeat(256), """
                {"amount": 10.00}"""), HttpStatus.BAD_REQUEST, "INVALID_IDEMPOTENCY_KEY");
    }

    // ----- replay -----

    @Test
    void retryWithSameKeyReplaysTheResponseAndDepositsOnce() {
        TestUser user = TestUsers.customer(mvc);
        String key = UUID.randomUUID().toString();
        String body = """
                {"amount": 25.00, "description": "salary"}""";

        MvcTestResult first = post(user, DEPOSITS, key, body);
        MvcTestResult retry = post(user, DEPOSITS, key, body);

        assertThat(first).hasStatus(HttpStatus.CREATED).doesNotContainHeader(IdempotencyHeaders.REPLAYED);
        assertThat(retry).hasStatus(HttpStatus.CREATED).hasHeader(IdempotencyHeaders.REPLAYED, "true");
        assertThat(body(retry)).isEqualTo(body(first));
        assertThat(balanceOf(user)).isEqualByComparingTo("25.00");
        assertThat(ledgerEntriesOf(user)).isEqualTo(1);
    }

    @Test
    void jsonFormattingDoesNotMatter() {
        TestUser user = TestUsers.customer(mvc);
        String key = UUID.randomUUID().toString();

        post(user, DEPOSITS, key, """
                {"amount": 5.00, "description": "x"}""");
        MvcTestResult retry = post(user, DEPOSITS, key, """
                {
                  "description" : "x",
                  "amount" : 5.00
                }""");

        assertThat(retry).hasStatus(HttpStatus.CREATED).hasHeader(IdempotencyHeaders.REPLAYED, "true");
        assertThat(balanceOf(user)).isEqualByComparingTo("5.00");
    }

    @Test
    void transferRetryReplaysTheSameTransferAndMovesMoneyOnce() {
        TestUser payer = TestUsers.customer(mvc);
        TestUser payee = TestUsers.customer(mvc);
        post(payer, DEPOSITS, UUID.randomUUID().toString(), """
                {"amount": 100.00}""");
        String key = UUID.randomUUID().toString();
        String body = """
                {"payee": "%s", "amount": 30.00}""".formatted(payee.email());

        MvcTestResult first = post(payer, TRANSFERS, key, body);
        MvcTestResult retry = post(payer, TRANSFERS, key, body);

        assertThat(retry).hasStatus(HttpStatus.CREATED).hasHeader(IdempotencyHeaders.REPLAYED, "true");
        String id = JsonPath.read(body(first), "$.id");
        assertThat(retry).bodyJson().extractingPath("$.id").isEqualTo(id);
        assertThat(retry).hasHeader(HttpHeaders.LOCATION, "http://localhost/api/v1/transfers/" + id);
        assertThat(balanceOf(payer)).isEqualByComparingTo("70.00");
        assertThat(balanceOf(payee)).isEqualByComparingTo("30.00");
    }

    // ----- misuse -----

    @Test
    void sameKeyWithDifferentBodyIsRejected() {
        TestUser user = TestUsers.customer(mvc);
        String key = UUID.randomUUID().toString();
        post(user, DEPOSITS, key, """
                {"amount": 10.00}""");

        MvcTestResult reused = post(user, DEPOSITS, key, """
                {"amount": 99.00}""");

        assertProblem(reused, HttpStatus.UNPROCESSABLE_CONTENT, "IDEMPOTENCY_KEY_REUSED");
        assertThat(balanceOf(user)).isEqualByComparingTo("10.00");
    }

    @Test
    void sameKeyOnAnotherEndpointIsRejected() {
        TestUser payer = TestUsers.customer(mvc);
        TestUser payee = TestUsers.customer(mvc);
        String key = UUID.randomUUID().toString();
        post(payer, DEPOSITS, key, """
                {"amount": 10.00}""");

        MvcTestResult transfer = post(payer, TRANSFERS, key, """
                {"payee": "%s", "amount": 10.00}""".formatted(payee.email()));

        assertProblem(transfer, HttpStatus.UNPROCESSABLE_CONTENT, "IDEMPOTENCY_KEY_REUSED");
        assertThat(balanceOf(payee)).isEqualByComparingTo("0.00");
    }

    @Test
    void keysAreScopedPerUser() {
        TestUser ana = TestUsers.customer(mvc);
        TestUser bia = TestUsers.customer(mvc);
        String key = UUID.randomUUID().toString();
        String body = """
                {"amount": 10.00}""";

        assertThat(post(ana, DEPOSITS, key, body)).doesNotContainHeader(IdempotencyHeaders.REPLAYED);
        assertThat(post(bia, DEPOSITS, key, body)).doesNotContainHeader(IdempotencyHeaders.REPLAYED);
        assertThat(balanceOf(ana)).isEqualByComparingTo("10.00");
        assertThat(balanceOf(bia)).isEqualByComparingTo("10.00");
    }

    @Test
    void failedRequestDoesNotUseUpTheKey() {
        TestUser payer = TestUsers.customer(mvc);
        TestUser payee = TestUsers.customer(mvc);
        String key = UUID.randomUUID().toString();
        String body = """
                {"payee": "%s", "amount": 10.00}""".formatted(payee.email());

        MvcTestResult refused = post(payer, TRANSFERS, key, body);
        post(payer, DEPOSITS, UUID.randomUUID().toString(), """
                {"amount": 10.00}""");
        MvcTestResult retried = post(payer, TRANSFERS, key, body);

        assertProblem(refused, HttpStatus.UNPROCESSABLE_CONTENT, "INSUFFICIENT_BALANCE");
        assertThat(retried).hasStatus(HttpStatus.CREATED).doesNotContainHeader(IdempotencyHeaders.REPLAYED);
        assertThat(balanceOf(payee)).isEqualByComparingTo("10.00");
    }

    // ----- concurrency -----

    @Test
    void concurrentDuplicatesDepositExactlyOnce() throws Exception {
        TestUser user = TestUsers.customer(mvc);
        String key = UUID.randomUUID().toString();
        DepositRequest request = new DepositRequest(new BigDecimal("7.00"), null);
        int threads = 10;
        CountDownLatch start = new CountDownLatch(1);

        List<Future<IdempotentResult<DepositResponse>>> futures = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return depositService.deposit(user.userId(), key, request);
                }));
            }
            start.countDown();

            List<IdempotentResult<DepositResponse>> results = new ArrayList<>();
            for (Future<IdempotentResult<DepositResponse>> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }

            assertThat(results).filteredOn(result -> !result.replayed()).hasSize(1);
            assertThat(results).extracting(result -> result.response().transactionId()).containsOnly(
                    results.getFirst().response().transactionId());
        }
        assertThat(balanceOf(user)).isEqualByComparingTo("7.00");
        assertThat(ledgerEntriesOf(user)).isEqualTo(1);
    }

    // ----- helpers -----

    private MvcTestResult post(TestUser user, String uri, String key, String json) {
        var request = mvc.post().uri(uri)
                .header(HttpHeaders.AUTHORIZATION, user.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json);
        if (key != null) {
            request = request.header("Idempotency-Key", key);
        }
        return request.exchange();
    }

    private static void assertProblem(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo(code);
    }

    private BigDecimal balanceOf(TestUser user) {
        return jdbc.queryForObject("select balance from accounts where id = ?", BigDecimal.class, user.accountId());
    }

    private int ledgerEntriesOf(TestUser user) {
        return jdbc.queryForObject("select count(*) from ledger_entries where account_id = ?", Integer.class,
                user.accountId());
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
