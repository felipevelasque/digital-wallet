# 7. Invariants enforced by the database

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

The application validates business rules, but bugs happen, and data can also reach the
database through scripts or other services. The most important invariants should not
depend on the Java code alone.

## Decision

Defense in depth: the database enforces the critical rules too.

- `CHECK (type = 'SYSTEM' OR balance >= 0)`: a user balance never goes negative.
- `CHECK (amount > 0)` on ledger rows, `CHECK (source <> destination)` on transactions.
- `UNIQUE (transaction_id, direction)`: at most one debit and one credit per transaction.
- `UNIQUE` on user e-mail and document.
- Triggers reject `UPDATE`, `DELETE` and `TRUNCATE` on the ledger tables (append-only).
- The schema is created only by Flyway migrations; Hibernate runs with `ddl-auto: validate`.

## Alternatives considered

- **Validate only in Java:** a single bug or a manual query can corrupt financial data.

## Consequences

- Invalid data is rejected even if the application has a bug.
- Tests cannot clean the ledger tables between runs (by design); integration tests use
  unique data instead.
- Known limitation: the database owner can still disable a trigger. In production the
  application would connect with a role that only has `INSERT` and `SELECT` on the ledger tables.
