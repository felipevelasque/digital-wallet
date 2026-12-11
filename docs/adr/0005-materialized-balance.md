# 5. Materialized balance updated in the same transaction

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

With the ledger as the source of truth ([ADR 4](0004-double-entry-ledger.md)), the balance
could be computed as `SUM(credits) - SUM(debits)`. That cost grows forever with the history:
an account with a million entries would sum a million rows on every read and every transfer.

## Decision

`accounts.balance` stores the current balance. Every operation, in **one database
transaction**:

1. locks the involved accounts;
2. checks the balance;
3. inserts the ledger entries;
4. updates `accounts.balance`.

Either everything is committed or nothing is. Only the ledger service writes entries and
balances, always together.

A **reconciliation test** asserts, for every account, that
`balance == SUM(credits) - SUM(debits)` and that total debits equal total credits.

## Alternatives considered

- **Always compute with `SUM`:** no duplication, but the cost grows without bound.
- **Periodic snapshots** (closing balance per day plus newer entries): scales to very
  large volumes, but adds a batch process this project does not need.

## Consequences

- Reading a balance is O(1).
- The balance is a cache that can always be rebuilt from the ledger.
- In production, reconciliation would also run as a scheduled, incremental job on a read
  replica; here it is an automated test.
