# CLAUDE.md

Guidance for AI coding assistants working on this repository.
Personal working agreements live in `CLAUDE.local.md` (git-ignored); read it too.

## Project

**digital-wallet**: a digital wallet REST API (a "mini Pix") built as a portfolio project for
junior back-end Java roles in fintechs and banks. The differentiator is depth, not size:
double-entry ledger, tested concurrency, idempotency, outbox, and documented decisions (ADRs).

Everything in the repository is in **English**: code, comments, SQL, commits, docs.

## Stack

Java 21 · Spring Boot 4.1.3 (Spring Framework 7, Hibernate 7, Jackson 3, Spring Security 7) ·
Maven Wrapper · PostgreSQL 17 · Flyway · JUnit 5 + Mockito + AssertJ · Testcontainers 2 ·
Docker Compose. No Lombok, no MapStruct (explicit code on purpose).

## Commands

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)   # macOS; the default JDK on this machine is 26
./mvnw verify                                        # build + all tests (Docker must be running)
docker compose up -d                                 # local PostgreSQL on localhost:5432 (db/user/pass: wallet)
java -jar target/digital-wallet-0.0.1-SNAPSHOT.jar   # run from the repo root so .env is found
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
| `ledger` | *(step 6)* `LedgerTransaction`, `LedgerEntry`, `LedgerService`, the only writer of entries and balances |
| `transfer`, `deposit`, `idempotency` | *(steps 6 to 8)* |
| `common` | `GlobalExceptionHandler`, domain exception base classes, `ClockConfig` |

Sub-packages inside a feature: `controller`, `service`, `domain`, `repository`, `dto`, `config`, created only when needed.

### Rules to keep

- **Business rules live in the domain classes** (e.g. `User.register`, `Document`, future
  `account.debit(amount)`), unit-testable without Spring. Controllers are thin; services orchestrate.
- **Domain exceptions know nothing about HTTP.** Extend `ResourceNotFoundException` (404),
  `ConflictException` (409), `BusinessRuleException` (422) or `UnauthorizedException` (401),
  each with a stable `code` (e.g. `INSUFFICIENT_BALANCE`). `GlobalExceptionHandler` maps them
  to Problem Details (RFC 9457) with `code` and `timestamp`.
- **Money:** `BigDecimal` + `NUMERIC(19,2)`, compare with `compareTo`, never `double` (ADR 6).
- **Ledger:** double entry (one DEBIT + one CREDIT per transaction), append-only (DB triggers
  reject UPDATE/DELETE/TRUNCATE), source of truth. `accounts.balance` is a materialized cache
  updated in the same DB transaction (ADRs 4, 5, 7). Deposits debit the SYSTEM account
  `00000000-0000-0000-0000-000000000001`, which may go negative.
- **Schema only via Flyway** (`src/main/resources/db/migration`, `V<n>__description.sql`).
  Never edit an applied migration; add a new one. Hibernate runs with `ddl-auto: validate`.
- **IDs:** UUID v7 via `@UuidGenerator(style = VERSION_7)` (ADR 10).
- **Security:** stateless JWT (HS256), deny by default. Public: `POST /api/v1/auth/register`,
  `POST /api/v1/auth/login`, `/actuator/health`, `/error`. The current user comes from the token
  (`@AuthenticationPrincipal Jwt`, `sub` = user id), never from an id in the URL. Roles claim
  `roles` maps to `ROLE_CUSTOMER` / `ROLE_MERCHANT`. Never log or return passwords, hashes or
  full CPFs (`Document.toString()` masks CPF).
- **Time:** inject `java.time.Clock` instead of calling `Instant.now()` in new code.
- **Every significant technical decision gets an ADR** in `docs/adr/` (Nygard format:
  Context, Decision, Alternatives considered, Consequences) plus a row in `docs/adr/README.md`.
  ADRs 0001 to 0014 exist. Accepted ADRs are not edited; a new ADR supersedes an old one.

## Tests

- Unit tests: plain JUnit for domain classes; Mockito (`@ExtendWith(MockitoExtension.class)`) for services.
- Integration tests: annotate with `@IntegrationTest` (`support/IntegrationTest`: `@SpringBootTest`
  + `@AutoConfigureMockMvc` + Testcontainers + profile `test`). Always use exactly this annotation
  so the Spring context and the PostgreSQL container are created once and shared.
- Use `MockMvcTester` (AssertJ style) for HTTP assertions.
- The ledger cannot be cleaned between tests (append-only). Every test creates **unique data**:
  `TestDocuments.randomCpf()/randomCnpj()`, `TestUsers.customer(mvc)/merchant(mvc)` (register +
  login through the API, returns ids and a bearer token).
- `@WebMvcTest` slices must name their controllers (`@WebMvcTest(controllers = X.class)`),
  otherwise every controller loads and fails on missing services.
- Test JWT key lives in `src/test/resources/application-test.yml`.
- Run `./mvnw verify` before every commit; all tests must pass.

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

## Git workflow

The project owner runs **all git commands** personally. Do not run git commands that change
state (`add`, `commit`, `push`, `branch`, `init`...); read-only ones (`status`, `log`, `diff`)
are fine. At the end of each step, propose the commands and Conventional Commits messages.
Usually two atomic commits per step: code (`feat(scope): ...`) and ADRs (`docs(adr): ...`).
Remote: `github.com/felipevelasque/digital-wallet` (private until Phase 1 is complete).

## Roadmap

### Phase 1: core (in progress)

| # | Step | Status |
|---|---|---|
| 1 | Project skeleton, Testcontainers smoke test | Done |
| 2 | Flyway schema: users, accounts (+ SYSTEM), ledger tables, immutability triggers | Done |
| 3 | Problem Details error handling | Done |
| 4 | Registration (BCrypt, CPF/CNPJ value object, user + account in one transaction) | Done |
| 5 | Login with JWT, security config, `GET /api/v1/accounts/me` | Done |
| 6 | Ledger service + deposit | Next |
| 7 | Transfer with pessimistic locking | |
| 8 | Idempotency (`Idempotency-Key`) | |
| 9 | Paginated statement | |
| 10 | Concurrency + reconciliation tests | |
| 11 | OpenAPI, Dockerfile, full Compose, CI, JaCoCo, Dependabot | |
| 12 | README with "Technical decisions" | |

Design notes for the remaining steps (agreed, not yet implemented):

- **Step 6:** JPA entities `LedgerTransaction` and `LedgerEntry` (`@org.hibernate.annotations.Immutable`).
  Domain methods `Account.credit(amount)` / `Account.debit(amount)`; `debit` throws an
  `InsufficientBalanceException` (`BusinessRuleException`, code `INSUFFICIENT_BALANCE`) for USER
  accounts. `LedgerService` is the only writer of entries and balances; it should require an
  existing transaction (`Propagation.MANDATORY`) and keep its repositories package-private.
  `POST /api/v1/deposits` `{amount, description}` → 201, amount positive with at most 2 decimals
  and a sensible maximum. Decide (and record in an ADR) how to avoid the SYSTEM account becoming
  a lock hot spot: it needs no balance check, so an atomic `UPDATE ... SET balance = balance - :amount`
  without a pessimistic lock is a candidate.
- **Step 7:** `POST /api/v1/transfers` `{payee (e-mail or CPF/CNPJ), amount, description}`. Only
  CUSTOMER may send (403 for MERCHANT, e.g. `@PreAuthorize("hasRole('CUSTOMER')")` with
  `@EnableMethodSecurity`). Self-transfer → 422, unknown payee → 404. Lock both accounts with
  `SELECT ... FOR UPDATE` (`@Lock(PESSIMISTIC_WRITE)`) **in ascending id order** to prevent deadlocks;
  set a lock timeout. ADR: pessimistic vs optimistic (hot accounts, derived balance). Also
  `GET /api/v1/transfers/{id}`, visible only to the sender or receiver.
- **Step 8:** migration `V3` with `idempotency_keys (user_id, key, request_hash, response_status,
  response_body jsonb, created_at, PRIMARY KEY (user_id, key))`. Header required on POST deposits
  and transfers (400 if missing). Insert the key in the **same transaction** as the operation:
  same key + same body hash → replay the stored response; same key + different body → 422.
  A concurrent duplicate blocks on the unique index until the first commits, then replays. ADR.
- **Step 9:** `GET /api/v1/accounts/me/statement?page=0&size=20` (max size 100), newest first, from
  `ledger_entries` (index `account_id, created_at DESC, id DESC`). Return a stable page DTO, not
  Spring's `Page` directly.
- **Step 10:** ~100 concurrent transfers of 1.00 from an account holding 50.00 → exactly 50 succeed
  and balances add up; crossed A→B / B→A transfers finish without deadlock; reconciliation: every
  `accounts.balance` equals credits − debits in the ledger, and total debits equal total credits.
  Use `ExecutorService` + `CountDownLatch`, calling the service layer.
- **Step 11:** springdoc-openapi 3.x (check compatibility with Boot 4.1) with a bearer auth scheme;
  permit `/swagger-ui/**` and `/v3/api-docs/**`. JaCoCo report. Multi-stage Dockerfile
  (Temurin 21 JRE, non-root user). Compose with the API service (`depends_on` healthy postgres,
  healthcheck on `/actuator/health`, `JWT_SECRET` from `.env`). GitHub Actions running
  `./mvnw verify`. Dependabot for Maven, GitHub Actions and Docker.
- **Step 12:** README in English: overview, how to run, API examples, architecture, "Technical
  decisions" summarizing and linking the ADRs, known limitations.

### Phase 2

Transfer states (PENDING → AUTHORIZED → COMPLETED / FAILED / REVERSED), reversal via reversing
ledger transaction, daily limit and business rules, lean React + TypeScript + Vite front-end
(login, balance, statement, transfer).

### Phase 3

Outbox pattern publishing events to RabbitMQ or Kafka with a notification consumer; simulated
external authorizer with timeout and retry (Resilience4j); correlation ID and Actuator;
sensitive data (CPF) masked in logs; deployment with a public URL (only with the owner's OK).
