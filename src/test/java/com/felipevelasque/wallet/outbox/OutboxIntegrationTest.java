package com.felipevelasque.wallet.outbox;

import static com.felipevelasque.wallet.support.TestMoney.customerWith;
import static com.felipevelasque.wallet.support.TestMoney.reverse;
import static com.felipevelasque.wallet.support.TestMoney.transfer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.felipevelasque.wallet.support.IntegrationTest;
import com.felipevelasque.wallet.support.TestUsers;
import com.felipevelasque.wallet.support.TestUsers.TestUser;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@IntegrationTest
class OutboxIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void transferRecordsACompletedEventWithItsContract() {
        TestUser payer = customerWith(mvc, "50.00");
        TestUser payee = TestUsers.customer(mvc);

        UUID transferId = transfer(mvc, payer, payee, "20.00");

        Map<String, Object> event = jdbc.queryForMap("""
                select aggregate_type, event_type, topic,
                       payload ->> 'transferId' as transfer_id,
                       payload ->> 'payerAccountId' as payer_account_id,
                       payload ->> 'payeeAccountId' as payee_account_id,
                       (payload ->> 'amount')::numeric as amount,
                       payload -> 'completedAt' is not null as has_completed_at,
                       payload -> 'topic' is not null as leaks_topic
                from outbox_events where aggregate_id = ?""", transferId);
        assertThat(event)
                .containsEntry("aggregate_type", "transfer")
                .containsEntry("event_type", "transfer.completed.v1")
                .containsEntry("topic", "wallet.transfer-events")
                .containsEntry("transfer_id", transferId.toString())
                .containsEntry("payer_account_id", payer.accountId().toString())
                .containsEntry("payee_account_id", payee.accountId().toString())
                .containsEntry("has_completed_at", true)
                .containsEntry("leaks_topic", false);
        assertThat((BigDecimal) event.get("amount")).isEqualByComparingTo("20.00");
    }

    @Test
    void reversalRecordsASecondEventForTheSameTransfer() {
        TestUser payer = customerWith(mvc, "50.00");
        TestUser payee = TestUsers.customer(mvc);
        UUID transferId = transfer(mvc, payer, payee, "20.00");

        reverse(mvc, payee, transferId);

        assertThat(eventTypesOf(transferId)).containsExactly("transfer.completed.v1", "transfer.reversed.v1");
    }

    @Test
    void failedTransferRecordsNoEvent() {
        TestUser payer = customerWith(mvc, "10.00");
        TestUser payee = TestUsers.customer(mvc);

        assertThat(transfer(mvc, payer, payee, "99.00", UUID.randomUUID().toString()))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);

        Integer events = jdbc.queryForObject(
                "select count(*) from outbox_events where payload ->> 'payerAccountId' = ?",
                Integer.class, payer.accountId().toString());
        assertThat(events).isZero();
    }

    @Test
    void replayedTransferRecordsNoSecondEvent() {
        TestUser payer = customerWith(mvc, "50.00");
        TestUser payee = TestUsers.customer(mvc);
        String key = UUID.randomUUID().toString();
        transfer(mvc, payer, payee, "20.00", key);

        assertThat(transfer(mvc, payer, payee, "20.00", key)).hasHeader("Idempotent-Replayed", "true");

        Integer events = jdbc.queryForObject(
                "select count(*) from outbox_events where payload ->> 'payerAccountId' = ?",
                Integer.class, payer.accountId().toString());
        assertThat(events).isOne();
    }

    @Test
    void relayPublishesPendingEvents() {
        TestUser payer = customerWith(mvc, "50.00");
        TestUser payee = TestUsers.customer(mvc);

        UUID transferId = transfer(mvc, payer, payee, "20.00");

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(jdbc.queryForObject(
                "select published_at is not null from outbox_events where aggregate_id = ?",
                Boolean.class, transferId)).isTrue());
    }

    private List<String> eventTypesOf(UUID transferId) {
        return jdbc.queryForList("select event_type from outbox_events where aggregate_id = ? order by occurred_at, id",
                String.class, transferId);
    }
}
