# 4. Double-entry ledger as the source of truth

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

A wallet must be able to explain every cent: why a balance is what it is, and prove
that no money was created or lost. Storing only a balance column loses that history.

## Decision

Every money movement is recorded in an append-only ledger:

- `ledger_transactions`: the header (what happened: `DEPOSIT` or `TRANSFER`, amount,
  source, destination).
- `ledger_entries`: exactly one `DEBIT` and one `CREDIT` of the same amount per transaction.

Deposits debit a **SYSTEM account** that represents the outside world, so even money
entering the wallet has two sides. As a result, the sum of all debits always equals the
sum of all credits.

Ledger rows are never updated or deleted. A mistake is corrected with a new, reversing
transaction (a refund).

## Alternatives considered

- **Balance column only:** simplest, but there is no audit trail and no way to detect
  or explain an inconsistency.
- **Single-entry log** (one row per transfer with from/to): keeps history, but loses the
  per-account view and the "debits = credits" check that catches bugs.

## Consequences

- Full audit trail; the account statement is a direct query on `ledger_entries`.
- Two rows per movement and an extra table, a small storage cost.
- The table is named `ledger_transactions` (not `transactions`) to avoid confusion with
  database transactions (`@Transactional`).
