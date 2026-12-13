package com.felipevelasque.wallet.transfer;

import static org.assertj.core.api.Assertions.assertThat;

import com.felipevelasque.wallet.support.IntegrationTest;
import com.felipevelasque.wallet.support.TestUsers;
import com.felipevelasque.wallet.support.TestUsers.TestUser;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@IntegrationTest
class TransferReversalIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void payeeReversesAndTheMoneyGoesBack() {
        TestUser payer = customerWith("100.00");
        TestUser payee = TestUsers.customer(mvc);
        String id = transfer(payer, payee, "30.00", "Dinner");

        MvcTestResult result = reverse(payee, id, UUID.randomUUID().toString());

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).doesNotContainHeader("Idempotent-Replayed");
        assertThat(result).bodyJson().extractingPath("$.id").isEqualTo(id);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("REVERSED");
        assertThat(balanceOf(payer)).isEqualByComparingTo("100.00");
        assertThat(balanceOf(payee)).isEqualByComparingTo("0.00");
        assertThat(get(payer, id)).bodyJson().extractingPath("$.status").isEqualTo("REVERSED");
    }

    @Test
    void reversalIsANewLedgerTransactionAndTheOriginalStaysIntact() {
        TestUser payer = customerWith("50.00");
        TestUser payee = TestUsers.customer(mvc);
        String id = transfer(payer, payee, "20.00", null);

        reverse(payee, id, UUID.randomUUID().toString());

        Map<String, Object> row = jdbc.queryForMap("""
                select o.type as original_type, r.type as reversal_type,
                       r.source_account_id, r.destination_account_id, r.amount
                from transfers t
                join ledger_transactions o on o.id = t.ledger_transaction_id
                join ledger_transactions r on r.id = t.reversal_transaction_id
                where t.id = ?::uuid""", id);
        assertThat(row).containsEntry("original_type", "TRANSFER").containsEntry("reversal_type", "REVERSAL")
                .containsEntry("source_account_id", payee.accountId())
                .containsEntry("destination_account_id", payer.accountId());
        assertThat((BigDecimal) row.get("amount")).isEqualByComparingTo("20.00");
    }

    @Test
    void statementShowsTheReversalLinkedToTheTransfer() {
        TestUser payer = customerWith("50.00");
        TestUser payee = TestUsers.customer(mvc);
        String id = transfer(payer, payee, "20.00", "Rent");
        reverse(payee, id, UUID.randomUUID().toString());

        MvcTestResult statement = mvc.get().uri("/api/v1/accounts/me/statement")
                .header(HttpHeaders.AUTHORIZATION, payer.bearer())
                .exchange();

        assertThat(statement).bodyJson().extractingPath("$.entries[*].type")
                .asArray().containsExactly("REVERSAL", "TRANSFER", "DEPOSIT");
        assertThat(statement).bodyJson().extractingPath("$.entries[*].direction")
                .asArray().containsExactly("CREDIT", "DEBIT", "CREDIT");
        assertThat(statement).bodyJson().extractingPath("$.entries[*].transferId")
                .asArray().containsExactly(id, id, null);
    }

    @Test
    void merchantCanRefund() {
        TestUser payer = customerWith("10.00");
        TestUser merchant = TestUsers.merchant(mvc);
        String id = transfer(payer, merchant, "10.00", null);

        assertThat(reverse(merchant, id, UUID.randomUUID().toString())).hasStatus(HttpStatus.OK);
        assertThat(balanceOf(payer)).isEqualByComparingTo("10.00");
    }

    @Test
    void payerGets403() {
        TestUser payer = customerWith("10.00");
        TestUser payee = TestUsers.customer(mvc);
        String id = transfer(payer, payee, "10.00", null);

        assertProblem(reverse(payer, id, UUID.randomUUID().toString()), HttpStatus.FORBIDDEN, "ONLY_PAYEE_CAN_REVERSE");
        assertThat(balanceOf(payee)).isEqualByComparingTo("10.00");
    }

    @Test
    void strangerAndUnknownIdGet404() {
        TestUser payer = customerWith("10.00");
        TestUser payee = TestUsers.customer(mvc);
        TestUser stranger = TestUsers.customer(mvc);
        String id = transfer(payer, payee, "10.00", null);

        assertProblem(reverse(stranger, id, UUID.randomUUID().toString()), HttpStatus.NOT_FOUND, "TRANSFER_NOT_FOUND");
        assertProblem(reverse(stranger, UUID.randomUUID().toString(), UUID.randomUUID().toString()),
                HttpStatus.NOT_FOUND, "TRANSFER_NOT_FOUND");
    }

    @Test
    void secondReversalWithAnotherKeyGets409() {
        TestUser payer = customerWith("10.00");
        TestUser payee = customerWith("50.00");
        String id = transfer(payer, payee, "10.00", null);
        reverse(payee, id, UUID.randomUUID().toString());

        assertProblem(reverse(payee, id, UUID.randomUUID().toString()), HttpStatus.CONFLICT, "INVALID_TRANSFER_STATUS");
        assertThat(balanceOf(payer)).isEqualByComparingTo("10.00");
    }

    @Test
    void sameKeyReplaysWithoutMovingMoneyAgain() {
        TestUser payer = customerWith("10.00");
        TestUser payee = customerWith("50.00");
        String id = transfer(payer, payee, "10.00", null);
        String key = UUID.randomUUID().toString();
        reverse(payee, id, key);

        MvcTestResult retry = reverse(payee, id, key);

        assertThat(retry).hasStatus(HttpStatus.OK).hasHeader("Idempotent-Replayed", "true");
        assertThat(retry).bodyJson().extractingPath("$.status").isEqualTo("REVERSED");
        assertThat(balanceOf(payee)).isEqualByComparingTo("50.00");
    }

    @Test
    void payeeWhoAlreadySpentTheMoneyGets422AndNothingChanges() {
        TestUser payer = customerWith("10.00");
        TestUser payee = TestUsers.customer(mvc);
        TestUser third = TestUsers.customer(mvc);
        String id = transfer(payer, payee, "10.00", null);
        transfer(payee, third, "5.00", null);

        assertProblem(reverse(payee, id, UUID.randomUUID().toString()),
                HttpStatus.UNPROCESSABLE_CONTENT, "INSUFFICIENT_BALANCE");
        assertThat(get(payer, id)).bodyJson().extractingPath("$.status").isEqualTo("COMPLETED");
        assertThat(balanceOf(payee)).isEqualByComparingTo("5.00");
    }

    @Test
    void transferOlderThanTheWindowGets422() {
        TestUser payer = customerWith("10.00");
        TestUser payee = TestUsers.customer(mvc);
        String id = transfer(payer, payee, "10.00", null);
        // transfers is not append-only, so backdating it keeps the ledger consistent; the payer's
        // daily usage moves with it, so the reconciliation still holds.
        jdbc.update("update transfers set created_at = now() - interval '91 days' where id = ?::uuid", id);
        jdbc.update("""
                update daily_transfer_usage
                set usage_date = ((now() - interval '91 days') at time zone 'America/Sao_Paulo')::date
                where account_id = ?""", payer.accountId());

        assertProblem(reverse(payee, id, UUID.randomUUID().toString()),
                HttpStatus.UNPROCESSABLE_CONTENT, "REVERSAL_WINDOW_EXPIRED");
    }

    @Test
    void idempotencyKeyIsRequired() {
        TestUser payer = customerWith("10.00");
        TestUser payee = TestUsers.customer(mvc);
        String id = transfer(payer, payee, "10.00", null);

        assertProblem(reverse(payee, id, null), HttpStatus.BAD_REQUEST, "IDEMPOTENCY_KEY_REQUIRED");
    }

    @Test
    void reversalRequiresAToken() {
        MvcTestResult result = mvc.post().uri("/api/v1/transfers/{id}/reversal", UUID.randomUUID())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    // ----- helpers -----

    private TestUser customerWith(String balance) {
        TestUser user = TestUsers.customer(mvc);
        MvcTestResult deposit = mvc.post().uri("/api/v1/deposits")
                .header(HttpHeaders.AUTHORIZATION, user.bearer())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"amount": %s}""".formatted(balance))
                .exchange();
        assertThat(deposit).hasStatus(HttpStatus.CREATED);
        return user;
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

    private MvcTestResult reverse(TestUser user, String transferId, String idempotencyKey) {
        var request = mvc.post().uri("/api/v1/transfers/{id}/reversal", transferId)
                .header(HttpHeaders.AUTHORIZATION, user.bearer());
        if (idempotencyKey != null) {
            request = request.header("Idempotency-Key", idempotencyKey);
        }
        return request.exchange();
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

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
