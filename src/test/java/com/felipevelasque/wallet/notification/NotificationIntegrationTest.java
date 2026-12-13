package com.felipevelasque.wallet.notification;

import static com.felipevelasque.wallet.support.TestMoney.customerWith;
import static com.felipevelasque.wallet.support.TestMoney.reverse;
import static com.felipevelasque.wallet.support.TestMoney.transfer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.felipevelasque.wallet.notification.service.NotificationService;
import com.felipevelasque.wallet.outbox.service.OutboxRelay;
import com.felipevelasque.wallet.support.IntegrationTest;
import com.felipevelasque.wallet.support.TestUsers;
import com.felipevelasque.wallet.support.TestUsers.TestUser;
import com.felipevelasque.wallet.transfer.event.TransferCompleted;
import com.felipevelasque.wallet.transfer.event.TransferEvents;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tools.jackson.databind.json.JsonMapper;

@IntegrationTest
class NotificationIntegrationTest {

    private static final String DEAD_LETTER_TOPIC = TransferEvents.TOPIC + ".DLT";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private ConsumerFactory<String, String> consumerFactory;

    @Autowired
    private JsonMapper jsonMapper;

    @Test
    void completedTransferEndsAsANotificationForThePayee() {
        TestUser payer = customerWith(mvc, "50.00");
        TestUser payee = TestUsers.customer(mvc);

        UUID transferId = transfer(mvc, payer, payee, "20.00");

        Map<String, Object> notification = awaitNotification(payee, "TRANSFER_RECEIVED");
        assertThat(notification).containsEntry("message", "You received R$ 20.00.")
                .containsEntry("event_id", eventIdOf(transferId, TransferCompleted.TYPE));
    }

    @Test
    void reversalEndsAsANotificationForThePayer() {
        TestUser payer = customerWith(mvc, "50.00");
        TestUser payee = TestUsers.customer(mvc);
        UUID transferId = transfer(mvc, payer, payee, "20.00");

        reverse(mvc, payee, transferId);

        assertThat(awaitNotification(payer, "TRANSFER_REVERSED"))
                .containsEntry("message", "A transfer of R$ 20.00 was reversed and returned to you.");
    }

    @Test
    void redeliveredEventCreatesOneNotification() {
        TestUser payee = TestUsers.customer(mvc);
        UUID eventId = UUID.randomUUID();
        String payload = completedPayload(payee, "15.00");

        notificationService.handle(eventId, TransferCompleted.TYPE, payload);
        notificationService.handle(eventId, TransferCompleted.TYPE, payload);

        assertThat(notificationCount(eventId)).isOne();
    }

    @Test
    void unknownEventTypeIsSkippedButMarkedProcessed() {
        UUID eventId = UUID.randomUUID();

        notificationService.handle(eventId, "transfer.something-new.v1", "{}");

        assertThat(notificationCount(eventId)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from processed_events where event_id = ?",
                Integer.class, eventId)).isOne();
    }

    @Test
    void malformedPayloadGoesToTheDeadLetterTopicWithoutSideEffects() {
        UUID eventId = UUID.randomUUID();
        String key = UUID.randomUUID().toString();
        ProducerRecord<String, String> record = new ProducerRecord<>(TransferEvents.TOPIC, key, "not json");
        record.headers()
                .add(OutboxRelay.EVENT_ID_HEADER, eventId.toString().getBytes(StandardCharsets.UTF_8))
                .add(OutboxRelay.EVENT_TYPE_HEADER, TransferCompleted.TYPE.getBytes(StandardCharsets.UTF_8));

        kafkaTemplate.send(record);

        assertThat(awaitDeadLetter(key).value()).isEqualTo("not json");
        assertThat(notificationCount(eventId)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from processed_events where event_id = ?",
                Integer.class, eventId)).as("claim rolled back").isZero();
    }

    @Test
    void recordWithoutHeadersGoesToTheDeadLetterTopic() {
        String key = UUID.randomUUID().toString();

        kafkaTemplate.send(TransferEvents.TOPIC, key, "{}");

        assertThat(awaitDeadLetter(key).key()).isEqualTo(key);
    }

    // ----- helpers -----

    private Map<String, Object> awaitNotification(TestUser user, String type) {
        String sql = "select message, event_id from notifications where account_id = ? and type = ?";
        await().atMost(Duration.ofSeconds(30))
                .until(() -> !jdbc.queryForList(sql, user.accountId(), type).isEmpty());
        return jdbc.queryForMap(sql, user.accountId(), type);
    }

    private UUID eventIdOf(UUID transferId, String type) {
        return jdbc.queryForObject("select id from outbox_events where aggregate_id = ? and event_type = ?",
                UUID.class, transferId, type);
    }

    private int notificationCount(UUID eventId) {
        return jdbc.queryForObject("select count(*) from notifications where event_id = ?", Integer.class, eventId);
    }

    private String completedPayload(TestUser payee, String amount) {
        return jsonMapper.writeValueAsString(new TransferCompleted(UUID.randomUUID(), UUID.randomUUID(),
                payee.accountId(), new BigDecimal(amount), Instant.now()));
    }

    /** Own group, from the oldest record: other tests' dead letters are skipped by key. */
    private ConsumerRecord<String, String> awaitDeadLetter(String key) {
        List<ConsumerRecord<String, String>> found = new ArrayList<>();
        try (Consumer<String, String> consumer = consumerFactory.createConsumer("dlt-test-" + UUID.randomUUID(), null)) {
            consumer.subscribe(List.of(DEAD_LETTER_TOPIC));
            await().atMost(Duration.ofSeconds(30)).until(() -> {
                consumer.poll(Duration.ofMillis(500)).forEach(record -> {
                    if (key.equals(record.key())) {
                        found.add(record);
                    }
                });
                return !found.isEmpty();
            });
        }
        return found.getFirst();
    }
}
