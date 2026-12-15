# 35. Prometheus metrics, a separate management port and health probes

- **Status:** Accepted
- **Date:** 2026-12-14

## Context

Logs and traces (ADRs 33, 34) explain one request. Operating the API also needs numbers over
time: error rates, latency, pool usage, consumer lag, and business signals such as "the outbox
stopped draining". An orchestrator (Docker, Kubernetes) also needs to know whether the process
is alive and whether it should receive traffic. None of this should be reachable from the
internet.

## Decision

- **Prometheus format** at `/actuator/prometheus` (`micrometer-registry-prometheus`): pull-based,
  the de facto standard, read by Prometheus, Grafana Agent, Datadog and others. Every meter has
  the tag `application=digital-wallet`.
- **Automatic metrics:** HTTP requests by URI template, method and status (latency included),
  JVM, HikariCP pool, Kafka clients (consumer lag: `kafka_consumer_fetch_manager_records_lag_max`).
- **Business metrics:**
  - `wallet.transfers{outcome=completed|reversed}`, counted **after commit**
    (`TransferOutcomes`) so a transaction rolled back at commit time is not counted;
  - `wallet.business.rejections{code}`, counted in one place (`GlobalExceptionHandler`) for
    every domain exception; codes are a fixed set, so the tag cardinality is bounded;
  - `wallet.outbox.pending` and `wallet.outbox.oldest.pending.age` (seconds), read on each
    scrape through the partial index of pending events (`OutboxMetrics`).
- **Management port 8081** (`MANAGEMENT_PORT`): the actuator leaves the API port. On 8080,
  `/actuator/**` does not exist (404). In Compose, 8081 is published on `127.0.0.1` only; in
  Kubernetes it would be reached by Prometheus and the kubelet on the cluster network. The
  security chain permits health and metrics without a token because that port is never public.
- **Probes:** `/actuator/health/liveness` (is the process alive?) and
  `/actuator/health/readiness` (can it take traffic?), the latter including the database. The
  Docker `HEALTHCHECK` uses readiness on 8081.
- **Kafka stays out of readiness, on purpose.** Thanks to the outbox, transfers keep working
  while Kafka is down; events wait and are published when it returns (checked manually: Kafka
  stopped, readiness UP, `wallet.outbox.pending` grew, then drained to 0). Taking the API out of
  traffic because of Kafka would throw that guarantee away. The readiness group lists its
  members explicitly, so a Kafka health indicator added later would not join it by accident.

### Suggested alerts (not configured: no Alertmanager yet)

- `wallet_outbox_oldest_pending_age_seconds > 60` for 5 min: Kafka or the relay is stuck.
- Messages in `wallet.transfer-events.DLT` (ADR 32): an event could not be processed.
- `kafka_consumer_fetch_manager_records_lag_max` growing for 10 min: the consumer is behind.
- 5xx rate above 1% of `http_server_requests` for 5 min.
- `hikaricp_connections_pending > 0` for 5 min: pool exhausted.
- `wallet_business_rejections_total{code="ACCOUNT_BUSY"}` spiking: lock contention.

## Alternatives considered

- **Protect `/actuator/prometheus` with a login on the API port:** Prometheus would need a
  credential, and metrics would still share the public port.
- **OTLP push instead of Prometheus pull:** ready to turn on (ADR 33) when a collector exists;
  pull needs nothing but the endpoint.
- **Kafka in readiness:** would turn a broker outage into an API outage.
- **Count transfers in the controller:** knows nothing about the commit; after-commit in the
  service layer is exact.
- **Grafana dashboards in the repository:** left out by choice; the metrics and the alerts above
  are the part worth defending.

## Consequences

- Tests reach the actuator through MockMvc on the API port (`management.server.port` follows
  `server.port` in the test profile); production uses 8081.
- The outbox gauges run two small queries per scrape.
- Adding a dashboard or alerts later is configuration, not code.
