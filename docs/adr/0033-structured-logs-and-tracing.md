# 33. Structured logs and tracing with Micrometer and OpenTelemetry

- **Status:** Accepted
- **Date:** 2026-12-14

## Context

Until now the API wrote plain-text logs with no link between the lines of one request. When a
client reports "my transfer failed", there was no way to find that request in the logs, and no
way to follow a transfer from the HTTP call to the notification created by the Kafka consumer
on another thread. Logs must also never carry personal data (LGPD): CPF, e-mail, name, password
or token.

## Decision

- **Tracing with Micrometer Tracing and the OpenTelemetry bridge** (`spring-boot-starter-opentelemetry`).
  Every HTTP request gets a trace; the W3C `traceparent` header is accepted from callers
  (gateway, another service) and continued. Sampling is 100% (`TRACING_SAMPLING_PROBABILITY`
  lowers it).
- **Every log line carries `traceId` and `spanId`** (Mapped Diagnostic Context). Locally the
  console stays plain text with `[traceId-spanId]`; in containers
  `LOGGING_STRUCTURED_FORMAT_CONSOLE=ecs` writes one JSON object per line in the Elastic Common
  Schema, the format log platforms (Elastic, Loki, Datadog) ingest without parsing rules. Both
  are native to Spring Boot; no Logback configuration file.
- **`traceId` in every Problem Details error** (`GlobalExceptionHandler`), next to `code` and
  `timestamp`. A client that reports an error sends this id, and support finds the whole request.
- **Business events logged at INFO with ids only:** `Transfer {id} completed|reversed` (after
  commit) and `Notification {id} created for event {id}`. Never amounts, names, documents or
  e-mails.
- **Exporters ready, not running:** there is no trace backend yet (Jaeger, Tempo). The trace
  exporter stays silent without an endpoint; the OTLP metrics exporter, on by default in the
  starter, is turned off (`OTLP_METRICS_EXPORT_ENABLED`) until a collector exists.
- **A test guards the logs:** `SensitiveDataLoggingIntegrationTest` captures the output of
  registration, login (right and wrong password), a validation error and a transfer by CPF, and
  fails if the CPF, an e-mail, a password or a token appears.

## Alternatives considered

- **A custom `X-Correlation-Id` header and filter:** the classic approach, but home-made. W3C
  Trace Context is the standard; gateways, proxies and APM tools already read and write it.
- **Brave (Zipkin) instead of OpenTelemetry:** works with Micrometer too, but OpenTelemetry is
  the vendor-neutral standard and what Spring Boot 4 provides a starter for.
- **OpenTelemetry Java agent:** instruments without code, but it is a second, opaque mechanism
  beside Spring's own observations, and harder to test.
- **Logstash encoder (`logstash-logback-encoder`):** an extra dependency and XML configuration;
  Spring Boot has structured logging built in since 3.4.
- **Masking personal data with a Logback filter:** a safety net that hides mistakes instead of
  preventing them. The rule is to never log the data, and a test enforces it.

## Consequences

- One id finds a request across all log lines, and (ADR 34) across Kafka.
- `@IntegrationTest` turns tracing and metrics on (`@AutoConfigureTracing`,
  `@AutoConfigureMetrics`); Spring Boot turns them off in tests by default.
- Seeing traces as a timeline needs a backend; adding one is configuration (an OTLP endpoint),
  not code.
