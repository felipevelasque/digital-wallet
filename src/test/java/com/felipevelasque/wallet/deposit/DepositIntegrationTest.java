package com.felipevelasque.wallet.deposit;

import static org.assertj.core.api.Assertions.assertThat;

import com.felipevelasque.wallet.account.domain.Account;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** {@code POST /api/v1/deposits}, end to end, checking the ledger rows in the database. */
@IntegrationTest
class DepositIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void depositCreditsTheAccountAndReturns201() {
        TestUser user = TestUsers.customer(mvc);

        MvcTestResult result = deposit(user, """
                {"amount": 150.75, "description": "First deposit"}""");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.accountId").isEqualTo(user.accountId().toString());
        assertThat(result).bodyJson().extractingPath("$.amount").isEqualTo(150.75);
        assertThat(result).bodyJson().extractingPath("$.balance").isEqualTo(150.75);
        assertThat(result).bodyJson().extractingPath("$.description").isEqualTo("First deposit");
        assertThat(balanceOf(user)).isEqualByComparingTo("150.75");
    }

    @Test
    void depositsAccumulate() {
        TestUser user = TestUsers.customer(mvc);

        deposit(user, """
                {"amount": 10}""");
        MvcTestResult second = deposit(user, """
                {"amount": 0.01}""");

        assertThat(second).bodyJson().extractingPath("$.balance").isEqualTo(10.01);
        assertThat(balanceOf(user)).isEqualByComparingTo("10.01");
    }

    @Test
    void depositWritesOneDebitOnSystemAndOneCreditOnTheAccount() {
        TestUser user = TestUsers.customer(mvc);

        MvcTestResult result = deposit(user, """
                {"amount": 42.00}""");
        UUID transactionId = UUID.fromString(JsonPath.read(body(result), "$.transactionId"));

        List<Map<String, Object>> entries = jdbc.queryForList("""
                select account_id, direction, amount from ledger_entries
                where transaction_id = ? order by direction""", transactionId);
        assertThat(entries).hasSize(2);
        assertThat(entries.get(0)).containsEntry("account_id", user.accountId())
                .containsEntry("direction", "CREDIT").containsEntry("amount", new BigDecimal("42.00"));
        assertThat(entries.get(1)).containsEntry("account_id", Account.SYSTEM_ACCOUNT_ID)
                .containsEntry("direction", "DEBIT").containsEntry("amount", new BigDecimal("42.00"));
    }

    @Test
    void depositLowersTheSystemBalanceByTheSameAmount() {
        TestUser user = TestUsers.customer(mvc);
        BigDecimal systemBefore = systemBalance();

        deposit(user, """
                {"amount": 99.99}""");

        assertThat(systemBalance()).isEqualByComparingTo(systemBefore.subtract(new BigDecimal("99.99")));
    }

    @Test
    void balanceMatchesTheLedger() {
        TestUser user = TestUsers.customer(mvc);

        deposit(user, """
                {"amount": 5.50}""");
        deposit(user, """
                {"amount": 4.50}""");

        BigDecimal fromLedger = jdbc.queryForObject("""
                select coalesce(sum(case direction when 'CREDIT' then amount else -amount end), 0)
                from ledger_entries where account_id = ?""", BigDecimal.class, user.accountId());
        assertThat(balanceOf(user)).isEqualByComparingTo(fromLedger).isEqualByComparingTo("10.00");
    }

    @Test
    void merchantCanReceiveDeposits() {
        TestUser merchant = TestUsers.merchant(mvc);

        assertThat(deposit(merchant, """
                {"amount": 1.00}""")).hasStatus(HttpStatus.CREATED);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"amount\": 0}",
            "{\"amount\": -10.00}",
            "{\"amount\": 10.001}",
            "{\"amount\": 10000.01}"
    })
    void invalidAmountIsRejectedAndNothingIsRecorded(String json) {
        TestUser user = TestUsers.customer(mvc);

        MvcTestResult result = deposit(user, json);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("VALIDATION_ERROR");
        assertThat(result).bodyJson().extractingPath("$.errors[0].field").isEqualTo("amount");
        assertThat(balanceOf(user)).isEqualByComparingTo("0.00");
    }

    @Test
    void maximumAmountIsAccepted() {
        TestUser user = TestUsers.customer(mvc);

        assertThat(deposit(user, """
                {"amount": 10000.00}""")).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void depositRequiresAToken() {
        MvcTestResult result = mvc.post().uri("/api/v1/deposits")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"amount": 10.00}""")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    // ----- helpers -----

    private MvcTestResult deposit(TestUser user, String json) {
        return mvc.post().uri("/api/v1/deposits")
                .header(HttpHeaders.AUTHORIZATION, user.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json)
                .exchange();
    }

    private BigDecimal balanceOf(TestUser user) {
        return jdbc.queryForObject("select balance from accounts where id = ?", BigDecimal.class, user.accountId());
    }

    private BigDecimal systemBalance() {
        return jdbc.queryForObject(
                "select balance from accounts where id = ?", BigDecimal.class, Account.SYSTEM_ACCOUNT_ID);
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
