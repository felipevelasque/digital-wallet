# CLAUDE.md

Guidance for AI coding assistants working on this repository.
Personal working agreements live in `CLAUDE.local.md` (git-ignored); read it too.

## Project

**digital-wallet**: a digital wallet REST API (a "mini Pix") built as a portfolio project for
junior back-end Java roles in fintechs and banks. The differentiator is depth, not size:
double-entry ledger, tested concurrency, idempotency, outbox, and documented decisions (ADRs).

Everything in the repository is in **English**: code, comments, SQL, commits, docs.

## Stack

Java 21 · Spring Boot 4.2.0 (Spring Framework 7.1, Hibernate 7, Jackson 3, Spring Security 7) ·
Maven Wrapper · PostgreSQL 17 · Flyway · Apache Kafka 4.4 (KRaft) · Micrometer (OpenTelemetry tracing,
Prometheus registry) · JUnit 5 + Mockito + AssertJ · Testcontainers 2 ·
Docker Compose. No Lombok, no MapStruct (explicit code on purpose).

## Commands

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)   # macOS; the default JDK on this machine is 26
./mvnw verify                                        # build + all tests (Docker must be running)
docker compose up -d postgres kafka                  # PostgreSQL on localhost:5432 (db/user/pass: wallet), Kafka on localhost:9092
java -jar target/digital-wallet-0.0.1-SNAPSHOT.jar   # run from the repo root so .env is found
docker compose up -d --build                         # whole stack in containers, API on localhost:8080, actuator on 127.0.0.1:8081
```

Local secrets: `.env` (git-ignored) created from `.env.example`. `JWT_SECRET` is required
(Base64, >= 32 bytes, `openssl rand -base64 32`); without it the app refuses to start.

## Architecture

Package by feature, layers inside (ADR 3). Root package `com.felipevelasque.wallet`:

| Package | Contents |
|---|---|
| `auth` | register, login, JWT (`JwtConfig`, `JwtProperties`, `SecurityConfig`, `TokenService`, `LoginService`, `RegistrationService`) |
| `user` | `User` entity, `Document` value object (CPF/CNPJ), `UserType` (CUSTOMER, MERCHANT) |
| `account` | `Account` entity (materialized balance), `GET /api/v1/accounts/me` |
| `ledger` | `LedgerTransaction`, `LedgerEntry` (`@Immutable`), `LedgerService` (`MANDATORY`, the only writer of entries and balances; its repository is package-private) |
| `deposit` | `POST /api/v1/deposits` (simulated cash-in from SYSTEM) |
| `transfer` | events `TransferCompleted` / `TransferReversed` (`transfer.event`, topic `wallet.transfer-events`, key = transfer id; ADR 30), `Transfer` entity with status machine (`TransferStatus`, ADR 27; table `transfers`, linked to its ledger transaction), `POST /api/v1/transfers` (CUSTOMER only, payee by e-mail or CPF/CNPJ), `GET /api/v1/transfers/{id}` (payer or payee only), `POST /api/v1/transfers/{id}/reversal` (payee only, 90 days, transfer row locked before the accounts; ADR 28), daily limit (`DailyTransferUsage`, `GET /api/v1/transfers/daily-limit`, `app.transfer.*`; ADR 29) |
| `statement` | `GET /api/v1/accounts/me/statement` (keyset pagination, opaque cursor; ADR 21) |
| `idempotency` | `Idempotency-Key` on money-moving POSTs: `IdempotencyService` (`MANDATORY`, package-private repository), table `idempotency_keys` |
| `outbox` | `OutboxService` (`MANDATORY`, package-private repository, saves the current `traceparent`), `IntegrationEvent`, `OutboxRelay` (polling publisher, `FOR UPDATE SKIP LOCKED`, `app.outbox.relay.*`, continues the saved trace; ADR 34), `OutboxMetrics` (pending gauges); table `outbox_events` (ADR 31) |
| `notification` | Kafka consumer of `wallet.transfer-events` (group `notification-service`), idempotent via `processed_events`, DLT `wallet.transfer-events.DLT` (ADR 32); table `notifications` |
| `common` | `GlobalExceptionHandler` (adds `traceId`, counts `wallet.business.rejections{code}`), domain exception base classes, `ClockConfig`, `OpenApiConfig` (springdoc; ADR 23), `KafkaConfig` (silent producer listener; ADR 30) |

Sub-packages inside a feature: `controller`, `service`, `domain`, `repository`, `dto`, `config`, created only when needed.

### Rules to keep

- **Business rules live in the domain classes** (e.g. `User.register`, `Document`, future
  `account.debit(amount)`), unit-testable without Spring. Controllers are thin; services orchestrate.
- **Domain exceptions know nothing about HTTP.** Extend `ResourceNotFoundException` (404),
  `ConflictException` (409), `BusinessRuleException` (422), `UnauthorizedException` (401) or
  `ForbiddenException` (403),
  each with a stable `code` (e.g. `INSUFFICIENT_BALANCE`). `GlobalExceptionHandler` maps them
  to Problem Details (RFC 9457) with `code` and `timestamp`. No `instance`: Spring Framework 7.1
  stopped setting it to the request path, and it is not re-added (ADR 26).
- **Money:** `BigDecimal` + `NUMERIC(19,2)`, compare with `compareTo`, never `double` (ADR 6).
- **Ledger:** double entry (one DEBIT + one CREDIT per transaction), append-only (DB triggers
  reject UPDATE/DELETE/TRUNCATE), source of truth. `accounts.balance` is a materialized cache
  updated in the same DB transaction (ADRs 4, 5, 7). Deposits debit the SYSTEM account
  `00000000-0000-0000-0000-000000000001`, which may go negative.
- **Locking:** accounts are locked with `PESSIMISTIC_WRITE` (3 s timeout) **in ascending id order**,
  USER accounts first and SYSTEM last (atomic update, no read). Load an account entity only through
  the ledger's lock; callers pass ids (`findIdByUserId`) to avoid stale entities in the persistence
  context. Lock timeout or deadlock → `503 ACCOUNT_BUSY` with `Retry-After`. A reversal locks its
  transfer row first (`findByIdForUpdate`, the first read of it in the transaction), then the
  accounts (ADR 28). A transfer locks the payer's `daily_transfer_usage` row before the accounts
  (ADR 29). Global order: idempotency key → transfer or daily usage → accounts.
- **Idempotency:** every new money-moving POST takes the `Idempotency-Key` header and runs its work
  through `IdempotencyService.execute(...)` inside the service's `@Transactional` method, so the key
  and the operation commit together (ADR 20). Tests send `UUID.randomUUID()` as the key.
- **Events:** a change other services must hear about records an `IntegrationEvent` through
  `OutboxService.record(...)` inside its own transaction, never by calling `KafkaTemplate`
  directly (ADR 31). Event types are versioned (`transfer.completed.v1`); an incompatible change
  is a new version. Every consumer is idempotent: claim the `event-id` header in
  `processed_events` in the same transaction as its work (ADR 32).
- **Observability (ADRs 33-35):** log with ids only (never amounts, names, documents, e-mails,
  tokens); `SensitiveDataLoggingIntegrationTest` guards it. Trace context travels as headers and
  columns, never inside an event payload. Business counters that depend on a commit count after
  commit (`TransferOutcomes`). Metric tags only from bounded sets (error codes, outcomes), never
  ids. Actuator lives on the management port 8081 (`MANAGEMENT_PORT`); readiness includes the
  database but deliberately not Kafka.
- **Schema only via Flyway** (`src/main/resources/db/migration`, `V<n>__description.sql`).
  Never edit an applied migration; add a new one. Hibernate runs with `ddl-auto: validate`.
- **IDs:** UUID v7 via `@UuidGenerator(style = VERSION_7)` (ADR 10).
- **Security:** stateless JWT (HS256), deny by default. Public: `POST /api/v1/auth/register`,
  `POST /api/v1/auth/login`, `/actuator/health`, `/error`, and the OpenAPI docs (`/v3/api-docs/**`,
  `/swagger-ui/**`, `/swagger-ui.html`). The current user comes from the token
  (`@AuthenticationPrincipal Jwt`, `sub` = user id), never from an id in the URL. Roles claim
  `roles` maps to `ROLE_CUSTOMER` / `ROLE_MERCHANT`. Never log or return passwords, hashes or
  full CPFs (`Document.toString()` masks CPF).
- **Time:** inject `java.time.Clock` instead of calling `Instant.now()` in new code.
- **Every significant technical decision gets an ADR** in `docs/adr/` (Nygard format:
  Context, Decision, Alternatives considered, Consequences) plus a row in `docs/adr/README.md`.
  ADRs 0001 to 0035 exist. Accepted ADRs are not edited; a new ADR supersedes an old one.
- **Comments: lean, never tutorial-style.** Comment only the *why* that the code cannot show:
  a non-obvious decision, a trap avoided, a deliberate deviation (e.g. lock order against deadlock,
  404 instead of 403, passing ids to avoid a stale persistence context). One or two lines; point to
  the ADR instead of repeating it. Do not explain what Spring/JPA/Java features do, restate the code
  ("Body of POST ...", "Mapped to 422"), or add class headers that only repeat the name. No comment
  is better than an obvious one. Never edit comments in an applied Flyway migration (checksum).

## Tests

- Unit tests: plain JUnit for domain classes; Mockito (`@ExtendWith(MockitoExtension.class)`) for services.
- Integration tests: annotate with `@IntegrationTest` (`support/IntegrationTest`: `@SpringBootTest`
  + `@AutoConfigureMockMvc` + `@AutoConfigureTracing` + `@AutoConfigureMetrics` + Testcontainers
  PostgreSQL and Kafka + profile `test`, where the actuator shares the MockMvc port). Always use exactly this annotation
  so the Spring context and the PostgreSQL container are created once and shared.
- Use `MockMvcTester` (AssertJ style) for HTTP assertions.
- Asynchronous results (relay, consumer) are awaited with Awaitility, never `Thread.sleep`.
  `support/TestMoney` deposits, transfers and reverses through the API.
- The ledger cannot be cleaned between tests (append-only). Every test creates **unique data**:
  `TestDocuments.randomCpf()/randomCnpj()`, `TestUsers.customer(mvc)/merchant(mvc)` (register +
  login through the API, returns ids and a bearer token).
- `@WebMvcTest` slices must name their controllers (`@WebMvcTest(controllers = X.class)`),
  otherwise every controller loads and fails on missing services.
- Test JWT key lives in `src/test/resources/application-test.yml`.
- `LedgerReconciliationIntegrationTest` runs last (`@Order`, `junit-platform.properties`) and checks
  the whole database: any test data written with SQL must keep balances and ledger consistent
  (or run in a rolled-back transaction). Test classes run one at a time (ADR 22).
- Run `./mvnw verify` before every commit; all tests must pass. `verify` also enforces the JaCoCo
  coverage floor (90% lines, 80% branches; report in `target/site/jacoco/index.html`). CI runs the
  same build plus `docker build` on every push to `main` (ADR 25).
- Surefire's `argLine` must keep `@{argLine}` first, or the JaCoCo agent is dropped.

## Spring Boot 4 gotchas

- Modular starters: `spring-boot-starter-webmvc`, `spring-boot-starter-flyway` (Flyway is not
  auto-configured without it), `spring-boot-starter-webmvc-test`.
- Test annotations moved: `org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest` /
  `AutoConfigureMockMvc`.
- Testcontainers 2: artifacts `testcontainers-postgresql`, `testcontainers-junit-jupiter`; class
  `org.testcontainers.postgresql.PostgreSQLContainer`.
- `HttpStatus.UNPROCESSABLE_CONTENT` (not `UNPROCESSABLE_ENTITY`).
- API locale is fixed to English (`spring.web.locale`) so validation messages are identical everywhere.
- Mockito runs as a `-javaagent` (surefire `argLine` in `pom.xml`).
- Observability: `spring-boot-starter-opentelemetry` turns OTLP metrics export on by default (off here
  via `OTLP_METRICS_EXPORT_ENABLED`). Test annotations `AutoConfigureTracing` / `AutoConfigureMetrics`
  live in `org.springframework.boot.micrometer.{tracing,metrics}.test.autoconfigure`
  (`spring-boot-starter-opentelemetry-test`).
- springdoc's minor line follows Boot's (3.2.x ↔ Boot 4.2). New endpoints: declare 201 and error
  codes with `@ApiResponse` (status + codes only; `OpenApiConfig` attaches the Problem schema).

## Git workflow

The project owner runs **all git commands** personally. Do not run git commands that change
state (`add`, `commit`, `push`, `branch`, `init`...); read-only ones (`status`, `log`, `diff`)
are fine. At the end of each step, propose the commands and Conventional Commits messages.
Usually two atomic commits per step: code (`feat(scope): ...`) and ADRs (`docs(adr): ...`).
Remote: `github.com/felipevelasque/digital-wallet`, **public** since Phase 1 was completed (2026-12-12):
never commit secrets or personal data; every commit is visible.

## Roadmap

### Phase 1: core (done)

| # | Step | Status |
|---|---|---|
| 1 | Project skeleton, Testcontainers smoke test | Done |
| 2 | Flyway schema: users, accounts (+ SYSTEM), ledger tables, immutability triggers | Done |
| 3 | Problem Details error handling | Done |
| 4 | Registration (BCrypt, CPF/CNPJ value object, user + account in one transaction) | Done |
| 5 | Login with JWT, security config, `GET /api/v1/accounts/me` | Done |
| 6 | Ledger service + deposit | Done |
| 7 | Transfer with pessimistic locking | Done |
| 8 | Idempotency (`Idempotency-Key`) | Done |
| 9 | Paginated statement (keyset cursor) | Done |
| 10 | Concurrency + reconciliation tests | Done |
| 11 | OpenAPI, Dockerfile, full Compose, CI, JaCoCo, Dependabot | Done |
| 12 | README with "Technical decisions" | Done |

### Phase 2

Reprioritized on 2026-12-12: back-end skills that fintech roles ask for (messaging, observability)
come before the front-end, which moved to Phase 3 as optional.

| # | Step | Status |
|---|---|---|
| 13 | Transfer entity with status machine (all five statuses; only COMPLETED reachable until Phase 3) | Done |
| 14 | Reversal (`POST /api/v1/transfers/{id}/reversal`, started by the payee, reversing ledger transaction) | Done |
| 15 | Daily limit and business rules | Done |
| 16 | Outbox pattern publishing transfer events to Kafka with an idempotent notification consumer (ADRs 30-32) | Done |
| 17 | Observability: ECS logs, tracing through outbox and Kafka, Prometheus metrics, probes, log-leak test (ADRs 33-35) | Done |

### Phase 3

Simulated external authorizer with timeout and retry (Resilience4j), which makes PENDING,
AUTHORIZED and FAILED reachable; deployment with a public URL (only with the owner's OK);
optional lean React + TypeScript + Vite front-end (login, balance, statement, transfer).
