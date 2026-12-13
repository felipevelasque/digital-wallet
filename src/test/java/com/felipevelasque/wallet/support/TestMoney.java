package com.felipevelasque.wallet.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.felipevelasque.wallet.support.TestUsers.TestUser;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Moves money through the API, each call with a new Idempotency-Key. */
public final class TestMoney {

    private TestMoney() {
    }

    public static TestUser customerWith(MockMvcTester mvc, String balance) {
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

    public static MvcTestResult transfer(MockMvcTester mvc, TestUser payer, TestUser payee, String amount,
            String idempotencyKey) {
        return mvc.post().uri("/api/v1/transfers")
                .header(HttpHeaders.AUTHORIZATION, payer.bearer())
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"payee": "%s", "amount": %s}""".formatted(payee.email(), amount))
                .exchange();
    }

    /** @return the new transfer's id */
    public static UUID transfer(MockMvcTester mvc, TestUser payer, TestUser payee, String amount) {
        MvcTestResult result = transfer(mvc, payer, payee, amount, UUID.randomUUID().toString());
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return UUID.fromString(JsonPath.read(body(result), "$.id"));
    }

    public static void reverse(MockMvcTester mvc, TestUser payee, UUID transferId) {
        MvcTestResult result = mvc.post().uri("/api/v1/transfers/{id}/reversal", transferId)
                .header(HttpHeaders.AUTHORIZATION, payee.bearer())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .exchange();
        assertThat(result).hasStatus(HttpStatus.OK);
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
