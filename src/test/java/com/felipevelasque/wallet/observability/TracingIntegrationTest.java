package com.felipevelasque.wallet.observability;

import static com.felipevelasque.wallet.support.TestMoney.customerWith;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.felipevelasque.wallet.support.IntegrationTest;
import com.felipevelasque.wallet.support.TestUsers;
import com.felipevelasque.wallet.support.TestUsers.TestUser;
import com.felipevelasque.wallet.transfer.event.TransferEvents;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** A caller's W3C traceparent is continued by the API, the outbox, Kafka and the consumer (ADRs 33, 34). */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class TracingIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ConsumerFactory<String, String> consumerFactory;

    @Test
    void errorResponseCarriesTheTraceIdOfTheRequest() {
        String traceId = randomTraceId();

        MvcTestResult result = mvc.get().uri("/api/v1/accounts/me")
                .header("traceparent", traceParent(traceId))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(result).bodyJson().extractingPath("$.traceId").isEqualTo(traceId);
    }

    @Test
    void requestWithoutTraceparentStillGetsATraceId() {
        MvcTestResult result = mvc.get().uri("/api/v1/accounts/me").exchange();

        assertThat(result).bodyJson().extractingPath("$.traceId").asString().matches("[0-9a-f]{32}");
    }

    @Test
    void transferTraceContinuesThroughTheOutboxKafkaAndTheConsumer(CapturedOutput output) {
        TestUser payer = customerWith(mvc, "50.00");
        TestUser payee = TestUsers.customer(mvc);
        String traceId = randomTraceId();

        MvcTestResult result = mvc.post().uri("/api/v1/transfers")
                .header(HttpHeaders.AUTHORIZATION, payer.bearer())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .header("traceparent", traceParent(traceId))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"payee": "%s", "amount": 10.00}""".formatted(payee.email()))
                .exchange();
        assertThat(result).hasStatus(HttpStatus.CREATED);
        String transferId = JsonPath.read(
                new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8), "$.id");

        String saved = jdbc.queryForObject(
                "select trace_parent from outbox_events where aggregate_id = ?::uuid", String.class, transferId);
        assertThat(saved).contains(traceId);
        String payload = jdbc.queryForObject(
                "select payload::text from outbox_events where aggregate_id = ?::uuid", String.class, transferId);
        assertThat(payload).doesNotContain(traceId);

        ConsumerRecord<String, String> published = awaitPublished(transferId);
        assertThat(header(published, "traceparent")).contains(traceId);

        UUID eventId = jdbc.queryForObject(
                "select id from outbox_events where aggregate_id = ?::uuid", UUID.class, transferId);
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertThat(output.getAll().lines()
                .filter(line -> line.contains("created for event " + eventId)))
                .singleElement().asString().contains(traceId));
    }

    private ConsumerRecord<String, String> awaitPublished(String transferId) {
        List<ConsumerRecord<String, String>> found = new ArrayList<>();
        try (Consumer<String, String> consumer = consumerFactory.createConsumer("trace-test-" + UUID.randomUUID(),
                null)) {
            consumer.subscribe(List.of(TransferEvents.TOPIC));
            await().atMost(Duration.ofSeconds(15)).until(() -> {
                consumer.poll(Duration.ofMillis(200)).forEach(record -> {
                    if (record.key().equals(transferId)) {
                        found.add(record);
                    }
                });
                return !found.isEmpty();
            });
        }
        return found.getFirst();
    }

    private static String header(ConsumerRecord<String, String> record, String name) {
        return new String(record.headers().lastHeader(name).value(), StandardCharsets.UTF_8);
    }

    private static String randomTraceId() {
        byte[] bytes = new byte[16];
        ThreadLocalRandom.current().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static String traceParent(String traceId) {
        return "00-" + traceId + "-00f067aa0ba902b7-01";
    }
}
