# Architecture Decision Records

Each file records one significant technical decision: the context, what was decided,
the alternatives that were rejected and the trade-offs accepted.
Format based on [Michael Nygard's template](https://cognitect.com/blog/2011/11/15/documenting-architecture-decisions).

ADRs are append-only, like the ledger: a decision that changes gets a new ADR that
supersedes the old one, instead of an edit.

| # | Decision | Status |
|---|---|---|
| [0001](0001-record-architecture-decisions.md) | Record architecture decisions | Accepted |
| [0002](0002-java-21-and-spring-boot-4.md) | Java 21 and Spring Boot 4.1 | Accepted |
| [0003](0003-package-by-feature.md) | Package by feature, layers inside | Accepted |
| [0004](0004-double-entry-ledger.md) | Double-entry ledger as the source of truth | Accepted |
| [0005](0005-materialized-balance.md) | Materialized balance updated in the same transaction | Accepted |
| [0006](0006-money-as-bigdecimal.md) | Money as `BigDecimal` / `NUMERIC(19,2)` | Accepted |
| [0007](0007-database-enforced-invariants.md) | Invariants enforced by the database | Accepted |
| [0008](0008-testcontainers-for-integration-tests.md) | Testcontainers instead of an in-memory database | Accepted |
| [0009](0009-problem-details-for-errors.md) | Problem Details (RFC 9457) for errors | Accepted |
| [0010](0010-uuid-v7-identifiers.md) | UUID v7 identifiers | Accepted |
| [0011](0011-password-hashing.md) | Password hashing with the delegating encoder (BCrypt) | Accepted |
| [0012](0012-document-value-object.md) | CPF/CNPJ as a domain value object | Accepted |
| [0013](0013-stateless-jwt-authentication.md) | Stateless authentication with JWT (HS256) | Accepted |
| [0014](0014-secrets-from-environment.md) | Secrets come from the environment and fail fast | Accepted |
| [0015](0015-ledger-service-single-writer.md) | The ledger service is the single writer of entries and balances | Accepted |
| [0016](0016-system-account-atomic-update.md) | Atomic update for the SYSTEM account balance | Accepted |
| [0017](0017-simulated-deposits.md) | Simulated deposits with a per-operation limit | Accepted |
| [0018](0018-pessimistic-locking-for-transfers.md) | Pessimistic locking, ordered, with a timeout, for transfers | Accepted |
| [0019](0019-transfer-api.md) | Transfer API: payee key, roles and visibility | Accepted |
| [0020](0020-idempotency-keys.md) | Idempotency keys stored in the same transaction | Accepted |
| [0021](0021-keyset-pagination-for-statement.md) | Keyset (cursor) pagination for the account statement | Accepted |
| [0022](0022-concurrency-and-reconciliation-tests.md) | Concurrency and reconciliation tests | Accepted |
| [0023](0023-openapi-documentation.md) | Code-first OpenAPI documentation with springdoc | Accepted |
| [0024](0024-container-image-and-compose.md) | Container image and full Compose stack | Accepted |
| [0025](0025-ci-coverage-and-dependency-updates.md) | Continuous integration, coverage gate and automated dependency updates | Accepted |
| [0026](0026-spring-boot-4-2-upgrade.md) | Upgrade to Spring Boot 4.2, Problem Details without `instance` | Accepted |
| [0027](0027-transfer-entity-and-status-machine.md) | Transfer entity with a status machine, separate from the ledger | Accepted |
| [0028](0028-transfer-reversal-with-row-lock.md) | Transfer reversal, guarded by a pessimistic lock on the transfer | Accepted |
| [0029](0029-daily-transfer-limit.md) | Daily transfer limit with a locked usage row per account and day | Accepted |
| [0030](0030-kafka-as-message-broker.md) | Apache Kafka as the message broker | Accepted |
| [0031](0031-transactional-outbox.md) | Transactional outbox with a polling publisher | Accepted |
| [0032](0032-idempotent-consumer-and-dead-letter-topic.md) | Idempotent consumer and dead letter topic | Accepted |
| [0033](0033-structured-logs-and-tracing.md) | Structured logs and tracing with Micrometer and OpenTelemetry | Accepted |
| [0034](0034-trace-propagation-through-outbox-and-kafka.md) | Trace propagation through the outbox and Kafka | Accepted |
| [0035](0035-metrics-management-port-and-probes.md) | Prometheus metrics, a separate management port and health probes | Accepted |
