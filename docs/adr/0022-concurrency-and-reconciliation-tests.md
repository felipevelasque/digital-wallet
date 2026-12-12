# 22. Concurrency and reconciliation tests

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

ADRs 4, 5, 16 and 18 make claims that single-request tests cannot prove: the balance never goes
negative under concurrent debits, crossed transfers do not deadlock, and the materialized balance
always matches the ledger. These failures only show up when requests overlap, which is exactly
when they cost money.

## Decision

- **Concurrency tests** (`TransferConcurrencyIntegrationTest`) call `TransferService` and
  `DepositService` directly, not HTTP: what is under test is the locking in PostgreSQL, and
  MockMvc would only add noise. Each task gets its own `Idempotency-Key`.
  - A fixed pool of one thread per task, and two `CountDownLatch`es: every thread signals it is
    ready and waits for one start signal, so the requests really overlap.
  - **100 transfers of 1.00 from an account holding 50.00:** exactly 50 succeed, exactly 50 fail
    with `INSUFFICIENT_BALANCE`, the payer ends at 0.00 and the payee at 50.00.
  - **Crossed transfers:** 50 A→B and 50 B→A at the same time; all 100 succeed.
  - **Concurrent deposits:** 50 deposits into one account; all counted, and the SYSTEM account
    moves by exactly the same amount (ADR 16).
  - Any other outcome (lock timeout, deadlock) is not counted: it fails the test.
- **Reconciliation tests** (`LedgerReconciliationIntegrationTest`) check the **whole database**
  in plain SQL, independent of the Java code that wrote the rows:
  - every `accounts.balance` equals its credits minus debits in `ledger_entries`;
  - total debits equal total credits, and all balances add up to zero (SYSTEM included);
  - every ledger transaction has exactly one debit on its source and one credit on its
    destination, both with the transaction's amount.
- **The reconciliation runs last** (`@Order(Integer.MAX_VALUE)` with the `OrderAnnotation` class
  orderer in `junit-platform.properties`). The shared, append-only database then holds the rows of
  every other test, so the check covers everything the suite did. Without the ordering it ran
  first, against an empty ledger, and proved nothing.
- **The tests were shown to fail on purpose:** without the ascending lock order PostgreSQL
  reported `deadlock detected`; without `PESSIMISTIC_WRITE` all 100 transfers succeeded against
  50.00 (lost update); a test fixture that skipped one balance update made the reconciliation fail.
  The code was restored after each check.
- Test data written with SQL (e.g. the equal-timestamp case in the statement tests) must update
  the balances too, or the reconciliation fails. Constraint tests that write inconsistent rows on
  purpose run inside a rolled-back transaction (`LedgerSchemaTest`).

## Alternatives considered

- **Calling the API over HTTP with a real server** (`RANDOM_PORT`): closer to production, but the
  thread pool of Tomcat and the HTTP client add timing noise, and the locking is the same.
- **Reconciliation scoped to the accounts created by the test:** independent of test order, but
  it would not notice a test or a code path elsewhere that breaks the ledger.
- **A reconciliation endpoint or scheduled job in production code now:** the right home in a real
  system, but nothing would call it yet. Documented as the next step instead.
- **Virtual threads for the tasks:** fewer resources, but the bottleneck is the connection pool
  and the row lock, not threads; platform threads mirror Tomcat's model.

## Consequences

- The locking and ledger guarantees are executable claims: a regression fails the build.
- The concurrency tests take a few seconds and depend on timing; they assert outcomes (counts and
  balances), never durations, so they stay deterministic.
- Test classes must keep running one at a time: parallel test execution would let other tests
  change the SYSTEM balance during the deposit check and run alongside the reconciliation.
- In production, the same SQL would run as a nightly job on a read replica, incrementally (only
  entries since the last checkpoint), alerting on any mismatch.
