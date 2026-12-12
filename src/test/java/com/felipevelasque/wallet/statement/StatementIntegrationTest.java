package com.felipevelasque.wallet.statement;

import static org.assertj.core.api.Assertions.assertThat;

import com.felipevelasque.wallet.account.domain.Account;
import com.felipevelasque.wallet.support.IntegrationTest;
import com.felipevelasque.wallet.support.TestUsers;
import com.felipevelasque.wallet.support.TestUsers.TestUser;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
class StatementIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void listsDepositsAndTransfersNewestFirst() {
        TestUser alice = TestUsers.customer(mvc);
        TestUser bob = TestUsers.customer(mvc);
        String depositId = deposit(alice, "50.00");
        String sentId = transfer(alice, bob, "20.00", "Rent");
        String receivedId = transfer(bob, alice, "5.00", null);

        MvcTestResult result = statement(alice, null, null);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.entries[*].transferId")
                .asArray().containsExactly(receivedId, sentId, null);
        assertThat(result).bodyJson().extractingPath("$.entries[2].transactionId").isEqualTo(depositId);
        assertThat(result).bodyJson().extractingPath("$.entries[*].direction")
                .asArray().containsExactly("CREDIT", "DEBIT", "CREDIT");
        assertThat(result).bodyJson().extractingPath("$.entries[*].type")
                .asArray().containsExactly("TRANSFER", "TRANSFER", "DEPOSIT");
        assertThat(result).bodyJson().extractingPath("$.entries[1].amount").isEqualTo(20.0);
        assertThat(result).bodyJson().extractingPath("$.entries[1].description").isEqualTo("Rent");
        assertThat(result).bodyJson().extractingPath("$.entries[0].createdAt").isNotNull();
        assertThat(result).bodyJson().extractingPath("$.nextCursor").isNull();
    }

    @Test
    void showsOnlyTheCallersOwnEntries() {
        TestUser alice = TestUsers.customer(mvc);
        TestUser stranger = TestUsers.customer(mvc);
        deposit(stranger, "10.00");

        MvcTestResult result = statement(alice, null, null);

        assertThat(result).bodyJson().extractingPath("$.entries").asArray().isEmpty();
        assertThat(result).bodyJson().extractingPath("$.nextCursor").isNull();
    }

    @Test
    void followingTheCursorVisitsEveryEntryOnce() {
        TestUser user = TestUsers.customer(mvc);
        List<String> expected = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            expected.addFirst(deposit(user, i + ".00"));
        }

        List<String> seen = new ArrayList<>();
        List<Integer> pageSizes = new ArrayList<>();
        String cursor = null;
        do {
            String body = body(statement(user, cursor, 2));
            List<String> ids = JsonPath.read(body, "$.entries[*].transactionId");
            seen.addAll(ids);
            pageSizes.add(ids.size());
            cursor = JsonPath.read(body, "$.nextCursor");
        } while (cursor != null);

        assertThat(pageSizes).containsExactly(2, 2, 1);
        assertThat(seen).containsExactlyElementsOf(expected);
    }

    @Test
    void newEntriesDoNotShiftTheNextPage() {
        TestUser user = TestUsers.customer(mvc);
        String oldest = deposit(user, "1.00");
        String middle = deposit(user, "2.00");
        String newest = deposit(user, "3.00");

        String firstPage = body(statement(user, null, 2));
        assertThat(JsonPath.<List<String>>read(firstPage, "$.entries[*].transactionId")).containsExactly(newest, middle);

        deposit(user, "4.00");
        MvcTestResult secondPage = statement(user, JsonPath.read(firstPage, "$.nextCursor"), 2);

        // With page/size (offset) this page would repeat "middle".
        assertThat(secondPage).bodyJson().extractingPath("$.entries[*].transactionId").asArray().containsExactly(oldest);
        assertThat(secondPage).bodyJson().extractingPath("$.nextCursor").isNull();
    }

    @Test
    void entriesWithTheSameTimestampAreNeitherSkippedNorRepeated() {
        TestUser user = TestUsers.customer(mvc);
        Instant sameInstant = Instant.parse("2026-01-01T12:00:00Z");
        List<String> ids = List.of(
                depositAt(user, "1.00", sameInstant), depositAt(user, "2.00", sameInstant),
                depositAt(user, "3.00", sameInstant));

        List<String> seen = new ArrayList<>();
        String cursor = null;
        do {
            String body = body(statement(user, cursor, 1));
            seen.addAll(JsonPath.<List<String>>read(body, "$.entries[*].transactionId"));
            cursor = JsonPath.read(body, "$.nextCursor");
        } while (cursor != null);

        assertThat(seen).containsExactlyInAnyOrderElementsOf(ids).hasSize(3);
    }

    @Test
    void defaultPageSizeIs20() {
        TestUser user = TestUsers.customer(mvc);
        for (int i = 0; i < 21; i++) {
            deposit(user, "1.00");
        }

        MvcTestResult result = statement(user, null, null);

        assertThat(result).bodyJson().extractingPath("$.entries.length()").isEqualTo(20);
        assertThat(result).bodyJson().extractingPath("$.nextCursor").isNotNull();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 101})
    void sizeOutOfRangeReturns400(int size) {
        TestUser user = TestUsers.customer(mvc);

        assertProblem(statement(user, null, size), HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
    }

    @Test
    void maximumSizeIsAccepted() {
        TestUser user = TestUsers.customer(mvc);

        assertThat(statement(user, null, 100)).hasStatus(HttpStatus.OK);
    }

    @Test
    void nonNumericSizeReturns400() {
        TestUser user = TestUsers.customer(mvc);

        MvcTestResult result = mvc.get().uri("/api/v1/accounts/me/statement?size=abc")
                .header(HttpHeaders.AUTHORIZATION, user.bearer())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void invalidCursorReturns400() {
        TestUser user = TestUsers.customer(mvc);

        assertProblem(statement(user, "not-a-cursor", null), HttpStatus.BAD_REQUEST, "INVALID_CURSOR");
    }

    @Test
    void statementRequiresAToken() {
        assertThat(mvc.get().uri("/api/v1/accounts/me/statement").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    // ----- helpers -----

    private MvcTestResult statement(TestUser user, String cursor, Integer size) {
        StringBuilder uri = new StringBuilder("/api/v1/accounts/me/statement?");
        if (cursor != null) {
            uri.append("cursor=").append(cursor).append('&');
        }
        if (size != null) {
            uri.append("size=").append(size);
        }
        return mvc.get().uri(uri.toString())
                .header(HttpHeaders.AUTHORIZATION, user.bearer())
                .exchange();
    }

    private String deposit(TestUser user, String amount) {
        MvcTestResult result = mvc.post().uri("/api/v1/deposits")
                .header(HttpHeaders.AUTHORIZATION, user.bearer())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"amount": %s}""".formatted(amount))
                .exchange();
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return JsonPath.read(body(result), "$.transactionId");
    }

    private String transfer(TestUser payer, TestUser payee, String amount, String description) {
        String descriptionJson = description == null ? "null" : "\"" + description + "\"";
        MvcTestResult result = mvc.post().uri("/api/v1/transfers")
                .header(HttpHeaders.AUTHORIZATION, payer.bearer())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"payee": "%s", "amount": %s, "description": %s}"""
                        .formatted(payee.email(), amount, descriptionJson))
                .exchange();
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return JsonPath.read(body(result), "$.id");
    }

    /**
     * The API stamps each deposit with the clock, so equal timestamps need SQL. Both balances are
     * updated too, keeping the ledger and the cached balances consistent for reconciliation checks.
     */
    private String depositAt(TestUser user, String amount, Instant createdAt) {
        UUID transactionId = UUID.randomUUID();
        Timestamp at = Timestamp.from(createdAt);
        transactionTemplate.executeWithoutResult(status -> {
            jdbc.update("""
                    insert into ledger_transactions (id, type, amount, source_account_id, destination_account_id, created_at)
                    values (?, 'DEPOSIT', ?::numeric, ?, ?, ?)""",
                    transactionId, amount, Account.SYSTEM_ACCOUNT_ID, user.accountId(), at);
            jdbc.update("""
                    insert into ledger_entries (transaction_id, account_id, direction, amount, created_at)
                    values (?, ?, 'DEBIT', ?::numeric, ?), (?, ?, 'CREDIT', ?::numeric, ?)""",
                    transactionId, Account.SYSTEM_ACCOUNT_ID, amount, at, transactionId, user.accountId(), amount, at);
            jdbc.update("update accounts set balance = balance - ?::numeric where id = ?", amount, Account.SYSTEM_ACCOUNT_ID);
            jdbc.update("update accounts set balance = balance + ?::numeric where id = ?", amount, user.accountId());
        });
        return transactionId.toString();
    }

    private static void assertProblem(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo(code);
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
