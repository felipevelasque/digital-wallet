package com.felipevelasque.wallet.observability;

import static com.felipevelasque.wallet.support.TestMoney.customerWith;
import static com.felipevelasque.wallet.support.TestMoney.transfer;
import static org.assertj.core.api.Assertions.assertThat;

import com.felipevelasque.wallet.support.IntegrationTest;
import com.felipevelasque.wallet.support.TestUsers;
import com.felipevelasque.wallet.support.TestUsers.TestUser;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Tests share the API port with the actuator; production moves it to 8081 (ADR 35). */
@IntegrationTest
class ActuatorIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Test
    void prometheusExposesHttpJvmPoolConsumerLagAndBusinessMetrics() {
        TestUser payer = customerWith(mvc, "50.00");
        TestUser payee = TestUsers.customer(mvc);
        transfer(mvc, payer, payee, "60.00", UUID.randomUUID().toString());
        transfer(mvc, payer, payee, "10.00");

        MvcTestResult result = mvc.get().uri("/actuator/prometheus").exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyText()
                .contains("http_server_requests_seconds_count")
                .contains("jvm_memory_used_bytes")
                .contains("hikaricp_connections_active")
                .contains("kafka_consumer_fetch_manager_records_lag_max")
                .contains("wallet_transfers_total{application=\"digital-wallet\",outcome=\"completed\"}")
                .contains("wallet_business_rejections_total{application=\"digital-wallet\",code=\"INSUFFICIENT_BALANCE\"}")
                .contains("wallet_outbox_pending")
                .contains("wallet_outbox_oldest_pending_age_seconds");
    }

    @Test
    void metricsNeedNoTokenButTheApiStillDoes() {
        assertThat(mvc.get().uri("/actuator/prometheus").exchange()).hasStatus(HttpStatus.OK);
        assertThat(mvc.get().uri("/api/v1/accounts/me").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void livenessIsUp() {
        MvcTestResult result = mvc.get().uri("/actuator/health/liveness").exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("UP");
    }

    @Test
    void readinessIsUpWithTheDatabase() {
        MvcTestResult result = mvc.get().uri("/actuator/health/readiness").exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("UP");
    }
}
