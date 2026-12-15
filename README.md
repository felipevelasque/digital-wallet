# Digital Wallet API

[![CI](https://github.com/felipevelasque/digital-wallet/actions/workflows/ci.yml/badge.svg)](https://github.com/felipevelasque/digital-wallet/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-blue)
![Spring Boot 4.2](https://img.shields.io/badge/Spring%20Boot-4.2-brightgreen)
![PostgreSQL 17](https://img.shields.io/badge/PostgreSQL-17-336791)
![Apache Kafka 4.4](https://img.shields.io/badge/Apache%20Kafka-4.4-231F20)

A digital wallet REST API, a "mini Pix": users register, deposit money and transfer it to each
other by e-mail or CPF/CNPJ. It is small on purpose. The focus is on getting money right: a
**double-entry ledger**, **concurrency that is tested**, **idempotent** money operations,
**events published reliably** through a transactional outbox, and
every significant decision recorded in an [ADR](docs/adr/README.md).

**Stack:** Java 21 · Spring Boot 4.2 · Spring Security (JWT) · PostgreSQL 17 · Flyway · Kafka ·
OpenTelemetry · Prometheus · JUnit 5 · Testcontainers · Docker · GitHub Actions

**Status:** Phase 1 (core API) and Phase 2 (transfer lifecycle, reversals, limits, events,
observability) complete. See the [roadmap](#roadmap).

## Where to look first

If you have five minutes, these files show the core of the project:

| File | What it shows |
|---|---|
| [`LedgerService`](src/main/java/com/felipevelasque/wallet/ledger/service/LedgerService.java) | The only writer of money: double entry, locks in ascending id order to rule out deadlocks |
| [`TransferConcurrencyIntegrationTest`](src/test/java/com/felipevelasque/wallet/transfer/TransferConcurrencyIntegrationTest.java) | 100 simultaneous transfers against a balance of 50: exactly 50 succeed |
| [`IdempotencyService`](src/main/java/com/felipevelasque/wallet/idempotency/service/IdempotencyService.java) | Safe retries: the key and the operation commit in the same transaction |
| [`V2__create_ledger.sql`](src/main/resources/db/migration/V2__create_ledger.sql) | Constraints and triggers that make the ledger append-only in the database itself |
| [`OutboxRelay`](src/main/java/com/felipevelasque/wallet/outbox/service/OutboxRelay.java) | Events written in the transfer's own transaction, then published to Kafka at least once |
| [`LedgerReconciliationIntegrationTest`](src/test/java/com/felipevelasque/wallet/ledger/LedgerReconciliationIntegrationTest.java) | Every balance must equal credits minus debits across the whole database |
| [`docs/adr`](docs/adr/README.md) | Every significant decision, with the alternatives that were rejected |

## Highlights

- **Double-entry, append-only ledger.** Every movement writes one debit and one credit; database
  triggers reject `UPDATE`, `DELETE` and `TRUNCATE` on ledger tables. The balance on the account is
  a cache updated in the same transaction. ([ADR 4](docs/adr/0004-double-entry-ledger.md),
  [5](docs/adr/0005-materialized-balance.md), [7](docs/adr/0007-database-enforced-invariants.md))
- **Concurrency proven by tests.** 100 simultaneous transfers of 1.00 from an account holding
  50.00 let exactly 50 through; crossed A→B / B→A transfers never deadlock. Pessimistic locks are
  taken in ascending id order with a 3 s timeout.
  ([ADR 18](docs/adr/0018-pessimistic-locking-for-transfers.md),
  [22](docs/adr/0022-concurrency-and-reconciliation-tests.md))
- **Idempotency keys.** A retried deposit or transfer never moves money twice, even when the
  duplicates arrive at the same time. ([ADR 20](docs/adr/0020-idempotency-keys.md))
- **Reliable events with Kafka.** Every completed or reversed transfer writes an event in the same
  transaction (transactional outbox); a relay publishes it to Kafka, and a notification consumer
  handles each event once even when it is delivered twice, with a dead letter topic for bad
  records. A Kafka outage delays notifications but never blocks or loses a transfer.
  ([ADR 30](docs/adr/0030-kafka-as-message-broker.md),
  [31](docs/adr/0031-transactional-outbox.md),
  [32](docs/adr/0032-idempotent-consumer-and-dead-letter-topic.md))
- **Observability.** One `traceId` follows a transfer from the HTTP request through the outbox
  and Kafka to the notification consumer; it is in every log line (JSON in containers) and in
  every error response. Prometheus metrics include business signals such as pending outbox
  events, on a management port that is never public. A test fails if a CPF, e-mail, password or
  token reaches the logs. ([ADR 33](docs/adr/0033-structured-logs-and-tracing.md),
  [34](docs/adr/0034-trace-propagation-through-outbox-and-kafka.md),
  [35](docs/adr/0035-metrics-management-port-and-probes.md))
- **Reconciliation.** A test checks the whole database after the suite: every balance equals
  credits minus debits, and total debits equal total credits.
- **Stateless JWT security**, deny by default, no IDOR: the current user always comes from the
  token. ([ADR 13](docs/adr/0013-stateless-jwt-authentication.md))
- **Production-minded tooling.** Problem Details errors, OpenAPI/Swagger, a non-root multi-stage
  Docker image, CI with a coverage gate, Dependabot.

## Running it

Requirements: Docker. Nothing else (no local Java or PostgreSQL needed).

```bash
cp .env.example .env
```

Set `JWT_SECRET` in `.env` to a random key, for example the output of `openssl rand -base64 32`.
Then start the API, its database and Kafka:

```bash
docker compose up -d --build
```

- API: http://localhost:8080
- Swagger UI: http://localhost:8080/swagger-ui.html (log in, then paste the `accessToken` into
  **Authorize**)
- Health and metrics (management port, bound to this machine only):
  http://localhost:8081/actuator/health/readiness and http://localhost:8081/actuator/prometheus

Stop with `docker compose down` (add `-v` to delete the data).

![Swagger UI listing the API endpoints](docs/images/swagger-ui.png)

### Running from the source

Requirements: Java 21 and Docker (for PostgreSQL, Kafka and the tests).

```bash
docker compose up -d postgres kafka
```

```bash
./mvnw verify
```

```bash
java -jar target/digital-wallet-0.0.1-SNAPSHOT.jar
```

`./mvnw verify` runs the unit and integration tests against a real PostgreSQL and a real Kafka
started by Testcontainers, and fails if line coverage drops below 90% (report in
`target/site/jacoco/index.html`).

## Using the API

<details>
<summary><b>A full flow with <code>curl</code></b> (register, log in, deposit, transfer, statement)</summary>

The CPFs below are valid test numbers; if you run the flow twice, change
the e-mails and CPFs, since they must be unique.

Register two customers:

```bash
curl -s -X POST localhost:8080/api/v1/auth/register -H 'Content-Type: application/json' \
  -d '{"name": "Alice", "document": "529.982.247-25", "email": "alice@example.com", "password": "secret123", "type": "CUSTOMER"}'

curl -s -X POST localhost:8080/api/v1/auth/register -H 'Content-Type: application/json' \
  -d '{"name": "Bob", "document": "526.018.159-06", "email": "bob@example.com", "password": "secret123", "type": "CUSTOMER"}'
```

Log in as Alice and keep the token:

```bash
TOKEN=$(curl -s -X POST localhost:8080/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"email": "alice@example.com", "password": "secret123"}' | sed -E 's/.*"accessToken":"([^"]+)".*/\1/')
```

Deposit 100.00 (simulated cash-in). Money-moving requests require an `Idempotency-Key`:

```bash
curl -s -X POST localhost:8080/api/v1/deposits -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -H "Idempotency-Key: $(uuidgen)" \
  -d '{"amount": 100.00, "description": "Salary"}'
```

Transfer 30.25 to Bob, by e-mail or CPF:

```bash
curl -s -i -X POST localhost:8080/api/v1/transfers -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -H "Idempotency-Key: $(uuidgen)" \
  -d '{"payee": "bob@example.com", "amount": 30.25, "description": "Dinner"}'
```

The response is `201 Created` with a `Location` header and the transfer's `status`
(`COMPLETED`). Sending the same request again with the
same key returns the same response with `Idempotent-Replayed: true`, and no money moves.

Check the balance and the statement (newest first, paginated by cursor):

```bash
curl -s localhost:8080/api/v1/accounts/me -H "Authorization: Bearer $TOKEN"
```

```bash
curl -s 'localhost:8080/api/v1/accounts/me/statement?size=20' -H "Authorization: Bearer $TOKEN"
```

</details>

Errors use Problem Details ([RFC 9457](https://www.rfc-editor.org/rfc/rfc9457)) with a stable
`code` that clients can rely on:

```json
{
  "detail": "Insufficient balance.",
  "status": 422,
  "title": "Unprocessable Content",
  "code": "INSUFFICIENT_BALANCE",
  "timestamp": "2026-12-12T16:19:09.110308960Z"
}
```

### Endpoints

| Method | Path | Auth | Description |
|---|---|---|---|
| `POST` | `/api/v1/auth/register` | public | Register a customer or merchant (creates the account) |
| `POST` | `/api/v1/auth/login` | public | Exchange e-mail and password for a JWT (1 h) |
| `GET` | `/api/v1/accounts/me` | token | Own account and balance |
| `GET` | `/api/v1/accounts/me/statement` | token | Own ledger entries, `?cursor=&size=` (1 to 100); transfer lines carry `transferId` |
| `POST` | `/api/v1/deposits` | token | Simulated deposit, up to 10,000.00 |
| `POST` | `/api/v1/transfers` | customer | Transfer to an e-mail or CPF/CNPJ |
| `GET` | `/api/v1/transfers/{id}` | token | A transfer, visible to its payer and payee only |
| `POST` | `/api/v1/transfers/{id}/reversal` | token | Full reversal by the payee, up to 90 days |
| `GET` | `/api/v1/transfers/daily-limit` | token | Today's limit (10,000.00), used and remaining |

## Architecture

Package by feature, with layers inside each feature
([ADR 3](docs/adr/0003-package-by-feature.md)):

```
com.felipevelasque.wallet
├── auth         register, login, JWT, security configuration
├── user         User entity, CPF/CNPJ value object
├── account      Account entity (materialized balance)
├── ledger       ledger transactions and entries; the only writer of entries and balances
├── deposit      simulated cash-in
├── transfer     transfers between users and their status machine
├── statement    paginated account statement
├── idempotency  Idempotency-Key handling
├── outbox       transactional outbox and the relay that publishes it to Kafka
├── notification Kafka consumer that turns transfer events into notifications
└── common       error handling (with traceId), clock, OpenAPI, Kafka
```

Business rules live in domain classes (`Account.debit`, `Document`, `LedgerTransaction`,
`Transfer`) and are
unit-tested without Spring. Controllers are thin; services orchestrate. The ledger repositories
are package-private, so no other feature can write ledger rows or balances
([ADR 15](docs/adr/0015-ledger-service-single-writer.md)).

What happens inside one transfer, all in a single database transaction:

```mermaid
sequenceDiagram
    participant C as Client
    participant T as TransferService
    participant I as IdempotencyService
    participant L as LedgerService
    participant DB as PostgreSQL
    C->>T: POST /transfers + Idempotency-Key
    T->>I: claim key (INSERT ... ON CONFLICT DO NOTHING)
    alt key already used
        I-->>C: stored response (Idempotent-Replayed: true)
    else new key
        T->>T: Transfer PENDING → AUTHORIZED
        T->>L: transfer(payer, payee, amount)
        L->>DB: lock both accounts, ascending id (FOR NO KEY UPDATE, 3 s timeout)
        L->>DB: debit payer, credit payee (balance check)
        L->>DB: insert ledger transaction + DEBIT + CREDIT
        T->>DB: insert transfer (COMPLETED, linked to the ledger transaction)
        T->>DB: insert outbox event transfer.completed.v1
        T->>I: store response with the key
        T-->>C: 201 Created
    end
```

After the commit, outside the request:

```mermaid
sequenceDiagram
    participant R as OutboxRelay
    participant DB as PostgreSQL
    participant K as Kafka
    participant N as Notification consumer
    loop every 500 ms
        R->>DB: lock pending events (FOR UPDATE SKIP LOCKED)
        R->>K: send, key = transfer id
        K-->>R: ack (acks=all)
        R->>DB: mark published, commit
    end
    K->>N: transfer.completed.v1
    N->>DB: claim event id + insert notification (one transaction)
    Note over N,DB: a redelivered event finds its id claimed and is skipped
```

## Technical decisions

Each decision has an ADR with the context, the alternatives and the trade-offs. The full list is
in [docs/adr](docs/adr/README.md); the main ones:

| Decision | Why | ADR |
|---|---|---|
| Double-entry ledger as the source of truth | Every cent is traceable; total debits always equal total credits | [4](docs/adr/0004-double-entry-ledger.md) |
| Balance materialized in the same transaction | Reading a balance never sums millions of rows, and it cannot disagree with the ledger | [5](docs/adr/0005-materialized-balance.md) |
| `BigDecimal` and `NUMERIC(19,2)` for money | `double` cannot represent 0.10 exactly; amounts are never rounded silently | [6](docs/adr/0006-money-as-bigdecimal.md) |
| Invariants enforced by the database | Triggers and constraints protect the ledger even from code that bypasses the service | [7](docs/adr/0007-database-enforced-invariants.md) |
| Testcontainers instead of H2 | Tests run on the same PostgreSQL as production: triggers, locks, `ON CONFLICT` | [8](docs/adr/0008-testcontainers-for-integration-tests.md) |
| Problem Details for errors | One standard error format with stable codes | [9](docs/adr/0009-problem-details-for-errors.md) |
| UUID v7 identifiers | Cannot be enumerated like 1, 2, 3, yet time-ordered, so indexes stay compact | [10](docs/adr/0010-uuid-v7-identifiers.md) |
| CPF/CNPJ as a value object | Validation and masking in one tested class instead of annotations scattered around | [12](docs/adr/0012-document-value-object.md) |
| Stateless JWT (HS256) via Spring's resource server | No session store; no hand-written token parsing | [13](docs/adr/0013-stateless-jwt-authentication.md) |
| Pessimistic locks in ascending id order, 3 s timeout | Money conflicts are expected, not rare; ordered locks rule out deadlocks; a timeout returns `503` instead of piling up requests | [18](docs/adr/0018-pessimistic-locking-for-transfers.md) |
| Idempotency keys in the same transaction | The key and the transfer commit or roll back together; no second store to disagree with | [20](docs/adr/0020-idempotency-keys.md) |
| Keyset (cursor) pagination for the statement | Stable pages while new entries arrive; same cost at any depth | [21](docs/adr/0021-keyset-pagination-for-statement.md) |
| Transfer status machine apart from the ledger | Statuses change; the ledger never does. Allowed transitions live in the domain and are guarded again by database constraints | [27](docs/adr/0027-transfer-entity-and-status-machine.md) |
| Reversal as a new ledger transaction, transfer row locked | The original is never edited; two simultaneous reversals of one transfer let exactly one through, proven by a test that fails without the lock | [28](docs/adr/0028-transfer-reversal-with-row-lock.md) |
| Daily limit in a locked row per account and day | Concurrent transfers cannot both fit in what is left; the day turns at midnight in São Paulo, not UTC | [29](docs/adr/0029-daily-transfer-limit.md) |
| Kafka as the message broker | A replayable log, ordered per transfer by the message key; what fintechs use | [30](docs/adr/0030-kafka-as-message-broker.md) |
| Transactional outbox with a polling publisher | The event commits with the transfer, so it is never lost nor sent for a rolled-back transfer | [31](docs/adr/0031-transactional-outbox.md) |
| Idempotent consumer and dead letter topic | At-least-once delivery handled once; a bad record goes aside instead of blocking its partition | [32](docs/adr/0032-idempotent-consumer-and-dead-letter-topic.md) |
| Tracing with Micrometer and OpenTelemetry, structured logs | W3C `traceparent` instead of a home-made correlation id; ECS JSON logs; `traceId` in every error; no personal data in logs, enforced by a test | [33](docs/adr/0033-structured-logs-and-tracing.md) |
| Trace carried through the outbox and Kafka | The relay continues the request's trace saved with the event, so one id covers HTTP → Kafka → consumer; never inside the payload | [34](docs/adr/0034-trace-propagation-through-outbox-and-kafka.md) |
| Prometheus metrics on a separate port, Kafka out of readiness | Metrics never face the internet; a Kafka outage must not take the API out of traffic, since the outbox keeps transfers working | [35](docs/adr/0035-metrics-management-port-and-probes.md) |
| Concurrency and reconciliation tests | The locking and ledger guarantees are executable claims, and the tests were shown to fail when the guarantees were removed | [22](docs/adr/0022-concurrency-and-reconciliation-tests.md) |

## Tests

- **Unit tests** for domain classes (plain JUnit) and services (Mockito).
- **Integration tests** through the HTTP API with `MockMvcTester` against PostgreSQL in
  Testcontainers; one Spring context and one container shared by the whole suite.
- **Concurrency tests:** 100 simultaneous transfers against a balance of 50, crossed transfers,
  concurrent deposits. Each was checked by removing the protection it covers and watching it fail
  (without locks, all 100 transfers succeed; without lock ordering, PostgreSQL reports a
  deadlock). The core of the first one:

  ```java
  deposit(payer, "50.00");

  List<Outcome> outcomes = runConcurrently(100, i -> transfer(payer, payee, "1.00"));

  assertThat(outcomes).filteredOn(Outcome.SUCCESS::equals).hasSize(50);
  assertThat(outcomes).filteredOn(Outcome.INSUFFICIENT_BALANCE::equals).hasSize(50);
  assertThat(balanceOf(payer)).isEqualByComparingTo("0.00");
  assertThat(balanceOf(payee)).isEqualByComparingTo("50.00");
  ```

- **Messaging tests** against a real Kafka: an event is recorded only when the transfer commits,
  a replayed request records none, the relay publishes, a duplicate delivery creates one
  notification, and a malformed record lands in the dead letter topic.
- **Observability tests:** a known `traceparent` is found in the outbox row, the Kafka header and
  the consumer's log line; the Prometheus endpoint exposes the business metrics; registration,
  login, errors and a transfer by CPF leave no personal data or secret in the captured log.
- **Reconciliation** runs last and checks the whole database in plain SQL.
- **CI** (GitHub Actions) runs everything on every push, enforces 90% line / 80% branch coverage
  and builds the Docker image ([ADR 25](docs/adr/0025-ci-coverage-and-dependency-updates.md)).

## Known limitations

Things deliberately left out of this version, and how they would be done:

- **Deposits are simulated:** money comes from an internal SYSTEM account. A real cash-in would
  come from a payment provider with asynchronous confirmation.
- **No token revocation or refresh:** tokens expire after 1 hour. Logout would need refresh
  tokens and a revocation list.
- **No rate limiting:** login and payee lookup can be brute-forced; an API gateway or Bucket4j
  would limit them. The payee lookup also reveals whether a key exists, as Pix does, which would
  need anti-fraud rules.
- **Full reversals only:** Pix also allows partial refunds, which would need the sum of the
  reversals per transfer and one more status.
- **One daily limit for everyone:** no Pix nighttime limit (R$ 1,000 from 20:00 to 06:00) and no
  per-customer limits, which would need their own buckets and rules for when changes apply.
- **Notifications are stored, not sent:** a real consumer would call a push or e-mail provider,
  and there is no endpoint to read them yet.
- **Outbox and processed events are never cleaned up:** a scheduled job would delete published
  events and processed ids after a retention period.
- **Idempotency keys never expire:** a scheduled job would delete keys older than 24 hours.
- **Reconciliation only in tests:** in production it would be a nightly, incremental job on a
  read replica, with alerts.
- **Single SYSTEM account:** every deposit locks the same row briefly; at very high volume it
  would be split or its balance left unmaterialized.
- **No trace backend or dashboards:** traces are only seen through their ids in the logs; an
  OpenTelemetry Collector with Jaeger or Tempo, Grafana and Alertmanager would complete it. The
  alerts worth having are listed in [ADR 35](docs/adr/0035-metrics-management-port-and-probes.md).
- **Development credentials** in `docker-compose.yml`; production would take them from the
  environment or a secrets manager, and would disable or protect Swagger.

## Roadmap

- **Phase 2 (done):**
  - [x] Transfer entity with a status machine (pending, authorized, completed, failed, reversed)
  - [x] Reversals as reversing ledger transactions, started by the payee
  - [x] Daily limits and business rules
  - [x] Outbox pattern publishing transfer events to Kafka, with an idempotent notification consumer
  - [x] Observability: structured logs, distributed tracing through Kafka, Prometheus metrics, no personal data in logs
- **Phase 3:** a simulated external authorizer with timeouts and retries (Resilience4j), a public
  deployment, and optionally a small React + TypeScript front-end.

## Tech stack

Java 21 · Spring Boot 4.2 (Spring Framework 7.1, Hibernate 7, Spring Security 7) · PostgreSQL 17 ·
Flyway · Apache Kafka (KRaft) · Micrometer (OpenTelemetry tracing, Prometheus metrics) · springdoc-openapi · JUnit 5, Mockito, AssertJ, Testcontainers · JaCoCo · Docker and
Docker Compose · GitHub Actions · Dependabot
