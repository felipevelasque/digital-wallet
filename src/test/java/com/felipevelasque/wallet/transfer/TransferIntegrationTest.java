package com.felipevelasque.wallet.transfer;

import static org.assertj.core.api.Assertions.assertThat;

import com.felipevelasque.wallet.account.repository.AccountRepository;
import com.felipevelasque.wallet.support.IntegrationTest;
import com.felipevelasque.wallet.support.TestDocuments;
import com.felipevelasque.wallet.support.TestUsers;
import com.felipevelasque.wallet.support.TestUsers.TestUser;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class TransferIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private AccountRepository accountRepository;

    // ----- POST: happy paths -----

    @Test
    void transferMovesMoneyAndReturns201WithLocation() {
        TestUser payer = customerWith("100.00");
        TestUser payee = TestUsers.customer(mvc);

        MvcTestResult result = transfer(payer, payee.email(), "30.25", "Dinner");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        String id = JsonPath.read(body(result), "$.id");
        assertThat(result).hasHeader(HttpHeaders.LOCATION, "http://localhost/api/v1/transfers/" + id);
        assertThat(result).bodyJson().extractingPath("$.payerAccountId").isEqualTo(payer.accountId().toString());
        assertThat(result).bodyJson().extractingPath("$.payeeAccountId").isEqualTo(payee.accountId().toString());
        assertThat(result).bodyJson().extractingPath("$.amount").isEqualTo(30.25);
        assertThat(result).bodyJson().extractingPath("$.description").isEqualTo("Dinner");
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("COMPLETED");
        assertThat(result).bodyJson().extractingPath("$.failureReason").isNull();
        assertThat(balanceOf(payer)).isEqualByComparingTo("69.75");
        assertThat(balanceOf(payee)).isEqualByComparingTo("30.25");
    }

    @Test
    void transferIsStoredAsCompletedAndLinkedToItsLedgerTransaction() {
        TestUser payer = customerWith("50.00");
        TestUser payee = TestUsers.customer(mvc);

        UUID id = UUID.fromString(JsonPath.read(body(transfer(payer, payee.email(), "12.00", null)), "$.id"));

        Map<String, Object> row = jdbc.queryForMap("""
                select t.status, t.amount as transfer_amount, l.type, l.amount as ledger_amount,
                       l.source_account_id, l.destination_account_id
                from transfers t join ledger_transactions l on l.id = t.ledger_transaction_id
                where t.id = ?""", id);
        assertThat(row).containsEntry("status", "COMPLETED").containsEntry("type", "TRANSFER")
                .containsEntry("source_account_id", payer.accountId())
                .containsEntry("destination_account_id", payee.accountId());
        assertThat((BigDecimal) row.get("ledger_amount")).isEqualByComparingTo((BigDecimal) row.get("transfer_amount"));
    }

    @Test
    void transferWritesOneDebitAndOneCredit() {
        TestUser payer = customerWith("50.00");
        TestUser payee = TestUsers.customer(mvc);

        UUID id = UUID.fromString(JsonPath.read(body(transfer(payer, payee.email(), "50.00", null)), "$.id"));

        List<Map<String, Object>> entries = jdbc.queryForList("""
                select e.account_id, e.direction, e.amount from ledger_entries e
                join transfers t on t.ledger_transaction_id = e.transaction_id
                where t.id = ? order by e.direction""", id);
        assertThat(entries).hasSize(2);
        assertThat(entries.get(0)).containsEntry("account_id", payee.accountId()).containsEntry("direction", "CREDIT");
        assertThat(entries.get(1)).containsEntry("account_id", payer.accountId()).containsEntry("direction", "DEBIT");
    }

    @Test
    void payeeCanBeFoundByFormattedCpf() {
        TestUser payer = customerWith("10.00");
        String cpf = TestDocuments.randomCpf();
        TestUser payee = TestUsers.customer(mvc, cpf);
        String formatted = "%s.%s.%s-%s".formatted(
                cpf.substring(0, 3), cpf.substring(3, 6), cpf.substring(6, 9), cpf.substring(9));

        assertThat(transfer(payer, formatted, "10.00", null)).hasStatus(HttpStatus.CREATED);
        assertThat(balanceOf(payee)).isEqualByComparingTo("10.00");
    }

    @Test
    void payeeEmailIgnoresCase() {
        TestUser payer = customerWith("10.00");
        TestUser payee = TestUsers.customer(mvc);

        assertThat(transfer(payer, payee.email().toUpperCase(), "1.00", null)).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void merchantCanReceive() {
        TestUser payer = customerWith("10.00");
        TestUser merchant = TestUsers.merchant(mvc);

        assertThat(transfer(payer, merchant.email(), "10.00", null)).hasStatus(HttpStatus.CREATED);
        assertThat(balanceOf(merchant)).isEqualByComparingTo("10.00");
    }

    @Test
    void wholeBalanceCanBeSent() {
        TestUser payer = customerWith("10.00");
        TestUser payee = TestUsers.customer(mvc);

        assertThat(transfer(payer, payee.email(), "10.00", null)).hasStatus(HttpStatus.CREATED);
        assertThat(balanceOf(payer)).isEqualByComparingTo("0.00");
    }

    // ----- POST: rules -----

    @Test
    void insufficientBalanceIsRejectedAndNothingMoves() {
        TestUser payer = customerWith("10.00");
        TestUser payee = TestUsers.customer(mvc);

        MvcTestResult result = transfer(payer, payee.email(), "10.01", null);

        assertProblem(result, HttpStatus.UNPROCESSABLE_CONTENT, "INSUFFICIENT_BALANCE");
        assertThat(balanceOf(payer)).isEqualByComparingTo("10.00");
        assertThat(balanceOf(payee)).isEqualByComparingTo("0.00");
        assertThat(ledgerEntriesOf(payee)).isZero();
        assertThat(transfersOf(payer)).isZero();
    }

    @Test
    void cannotTransferToYourself() {
        TestUser payer = customerWith("10.00");

        assertProblem(transfer(payer, payer.email(), "1.00", null), HttpStatus.UNPROCESSABLE_CONTENT, "SELF_TRANSFER");
    }

    @Test
    void unknownPayeeReturns404() {
        TestUser payer = customerWith("10.00");

        assertProblem(transfer(payer, TestUsers.uniqueEmail(), "1.00", null), HttpStatus.NOT_FOUND, "PAYEE_NOT_FOUND");
        assertProblem(transfer(payer, TestDocuments.randomCpf(), "1.00", null), HttpStatus.NOT_FOUND, "PAYEE_NOT_FOUND");
    }

    @Test
    void invalidPayeeDocumentReturns422() {
        TestUser payer = customerWith("10.00");

        assertProblem(transfer(payer, "123.456.789-00", "1.00", null), HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_DOCUMENT");
    }

    @Test
    void merchantCannotSendMoney() {
        TestUser merchant = TestUsers.merchant(mvc);
        TestUser payee = TestUsers.customer(mvc);

        assertProblem(transfer(merchant, payee.email(), "1.00", null), HttpStatus.FORBIDDEN, "FORBIDDEN");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1.00", "1.001", "10000.01"})
    void invalidAmountReturns400(String amount) {
        TestUser payer = customerWith("10.00");
        TestUser payee = TestUsers.customer(mvc);

        assertProblem(transfer(payer, payee.email(), amount, null), HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
    }

    @Test
    void transferRequiresAToken() {
        MvcTestResult result = mvc.post().uri("/api/v1/transfers")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"payee": "someone@test.com", "amount": 1.00}""")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    // ----- POST: locking -----

    @Test
    void givesUpWith503WhenTheAccountStaysLocked() throws Exception {
        TestUser payer = customerWith("10.00");
        TestUser payee = TestUsers.customer(mvc);
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        // Another transaction grabs the payer's account and keeps it locked.
        CompletableFuture<Void> holder = CompletableFuture.runAsync(() -> transactionTemplate.executeWithoutResult(status -> {
            accountRepository.findByIdForUpdate(payer.accountId());
            locked.countDown();
            await(release);
        }));
        assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

        try {
            Instant start = Instant.now();
            MvcTestResult result = transfer(payer, payee.email(), "1.00", null);
            Duration waited = Duration.between(start, Instant.now());

            assertProblem(result, HttpStatus.SERVICE_UNAVAILABLE, "ACCOUNT_BUSY");
            assertThat(result).hasHeader(HttpHeaders.RETRY_AFTER, "1");
            assertThat(waited).isBetween(Duration.ofMillis(2500), Duration.ofSeconds(8));
        } finally {
            release.countDown();
            holder.get(10, TimeUnit.SECONDS);
        }
        assertThat(balanceOf(payer)).isEqualByComparingTo("10.00");
        assertThat(balanceOf(payee)).isEqualByComparingTo("0.00");
    }

    // ----- GET -----

    @Test
    void payerAndPayeeCanReadTheTransfer() {
        TestUser payer = customerWith("10.00");
        TestUser payee = TestUsers.customer(mvc);
        String id = JsonPath.read(body(transfer(payer, payee.email(), "4.00", "Coffee")), "$.id");

        for (TestUser user : List.of(payer, payee)) {
            MvcTestResult result = get(user, id);
            assertThat(result).hasStatus(HttpStatus.OK);
            assertThat(result).bodyJson().extractingPath("$.id").isEqualTo(id);
            assertThat(result).bodyJson().extractingPath("$.amount").isEqualTo(4.0);
            assertThat(result).bodyJson().extractingPath("$.description").isEqualTo("Coffee");
            assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("COMPLETED");
        }
    }

    @Test
    void anyoneElseGets404() {
        TestUser payer = customerWith("10.00");
        TestUser payee = TestUsers.customer(mvc);
        TestUser stranger = TestUsers.customer(mvc);
        String id = JsonPath.read(body(transfer(payer, payee.email(), "4.00", null)), "$.id");

        assertProblem(get(stranger, id), HttpStatus.NOT_FOUND, "TRANSFER_NOT_FOUND");
    }

    @Test
    void depositIsNotATransfer() {
        TestUser user = TestUsers.customer(mvc);
        String depositId = JsonPath.read(body(deposit(user, "5.00")), "$.transactionId");

        assertProblem(get(user, depositId), HttpStatus.NOT_FOUND, "TRANSFER_NOT_FOUND");
    }

    @Test
    void unknownIdGets404() {
        TestUser user = TestUsers.customer(mvc);

        assertProblem(get(user, UUID.randomUUID().toString()), HttpStatus.NOT_FOUND, "TRANSFER_NOT_FOUND");
    }

    @Test
    void malformedIdGets400() {
        TestUser user = TestUsers.customer(mvc);

        assertThat(get(user, "not-a-uuid")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    // ----- helpers -----

    private TestUser customerWith(String balance) {
        TestUser user = TestUsers.customer(mvc);
        assertThat(deposit(user, balance)).hasStatus(HttpStatus.CREATED);
        return user;
    }

    private MvcTestResult deposit(TestUser user, String amount) {
        return mvc.post().uri("/api/v1/deposits")
                .header(HttpHeaders.AUTHORIZATION, user.bearer())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"amount": %s}""".formatted(amount))
                .exchange();
    }

    private MvcTestResult transfer(TestUser payer, String payee, String amount, String description) {
        String descriptionJson = description == null ? "null" : "\"" + description + "\"";
        return mvc.post().uri("/api/v1/transfers")
                .header(HttpHeaders.AUTHORIZATION, payer.bearer())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"payee": "%s", "amount": %s, "description": %s}""".formatted(payee, amount, descriptionJson))
                .exchange();
    }

    private MvcTestResult get(TestUser user, String id) {
        return mvc.get().uri("/api/v1/transfers/{id}", id)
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

    private int ledgerEntriesOf(TestUser user) {
        return jdbc.queryForObject("select count(*) from ledger_entries where account_id = ?", Integer.class,
                user.accountId());
    }

    private int transfersOf(TestUser payer) {
        return jdbc.queryForObject("select count(*) from transfers where payer_account_id = ?", Integer.class,
                payer.accountId());
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(15, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
