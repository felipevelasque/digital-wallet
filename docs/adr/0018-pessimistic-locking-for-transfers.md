# 18. Pessimistic locking, ordered, with a timeout, for transfers

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

A transfer reads the payer's balance, checks it, and writes both balances. If two transfers
from the same account run at the same time, both can read 100.00, both see enough money for
80.00, and both commit: the account ends at 20.00 having sent 160.00 (a **lost update**, and
real money created out of nothing). The database CHECK (`balance >= 0`) would stop a negative
result, but not two updates that each look correct on their own.

Wallet accounts are "hot": the same account is often debited many times in a short period
(a merchant receiving, a user paying several bills).

## Decision

- **Pessimistic locking:** `LedgerService.transfer` loads both accounts with
  `@Lock(PESSIMISTIC_WRITE)`. On PostgreSQL, Hibernate issues `SELECT ... FOR NO KEY UPDATE`,
  which blocks other writers of the row but not inserts of rows that reference it by foreign key
  (the ledger entries), so it protects the balance without blocking more than needed.
- **Ascending id order:** both accounts are always locked smaller id first, whatever the
  direction of the transfer. A→B and B→A therefore ask for the locks in the same order and
  cannot each hold one while waiting for the other (**deadlock**). Deposits follow the same rule
  (USER account first, SYSTEM last, [ADR 16](0016-system-account-atomic-update.md)).
- **Lock timeout of 3 seconds** (`jakarta.persistence.lock.timeout` hint). Hibernate 7.4 applies
  it on PostgreSQL by setting the connection's `lock_timeout` around the locking query only.
  Without it, one stuck transaction would make every request on that account wait indefinitely,
  each holding a connection from the pool until the pool ran out.
- **Lock failures return `503 ACCOUNT_BUSY` with `Retry-After: 1`.** A timeout or a deadlock
  detected by the database surfaces as Spring's `PessimisticLockingFailureException`. The
  transaction is rolled back, nothing was written, and retrying is safe (and fully safe for
  duplicates once idempotency keys exist, step 8).
- **Validate before locking:** the ledger transaction (amount, accounts) is built before the
  locks are taken, so invalid input never holds a lock.

## Alternatives considered

- **Optimistic locking (`@Version`):** no waiting; a conflicting update fails at commit and must
  be retried. Excellent when conflicts are rare. On hot accounts conflicts are frequent, so
  most of the work becomes failed attempts and retries, and every client must implement them.
- **Atomic conditional update** (`UPDATE ... SET balance = balance - :x WHERE id = :id AND balance >= :x`,
  checking the row count): very fast, but moves the balance rule from the domain into SQL and
  needs a second statement for the payee. Used only where no rule is needed: the SYSTEM account.
- **`SERIALIZABLE` isolation:** the database detects the anomaly and aborts one transaction;
  correct, but every transaction can fail with a serialization error and must be retried.
- **Locking both rows in one query (`WHERE id IN (...) ORDER BY id FOR UPDATE`):** one round trip
  instead of two, but its ordering guarantee is subtle; two explicit, ordered queries are
  easier to read and to defend.
- **A global `lock_timeout` for every connection** (e.g. Hikari `connection-init-sql`): no extra
  statements, but it would also apply to migrations and any other query. The per-query hint costs
  three small statements per lock (read, set, restore) and states the intent where the lock is.

## Consequences

- No lost updates and no deadlocks between transfers, which the concurrency tests in step 10
  will exercise (100 parallel transfers; crossed A→B / B→A).
- Transfers from the same account are serialized; transfers between unrelated accounts run in
  parallel.
- Under heavy contention on one account, some requests get a 503 after 3 seconds instead of
  waiting indefinitely: the client sees a clear, retryable failure.
