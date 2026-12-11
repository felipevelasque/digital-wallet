# 16. Atomic update for the SYSTEM account balance

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

Every deposit debits the same row: the SYSTEM account (`00000000-...-000000000001`). If each
deposit locked it with `SELECT ... FOR UPDATE` at the start of the transaction, all deposits in
the whole wallet would queue behind each other for the entire duration of each transaction: a
**lock hot spot**. Unlike a USER account, the SYSTEM account needs no balance check (it may go
negative), so there is no reason to read it before changing it.

## Decision

- The SYSTEM balance is changed with one atomic statement, with no prior read:
  `UPDATE accounts SET balance = balance + :delta WHERE id = :system AND type = 'SYSTEM'`
  (`AccountRepository.addToSystemBalance`, `@Modifying(flushAutomatically = true)`).
- It is the **last statement** of the deposit. The ledger inserts and the user's balance update
  are flushed before it, so the SYSTEM row lock (every `UPDATE` takes one until commit) is held
  only between this statement and the commit, instead of for the whole transaction.
  Verified in the SQL log: lock user account → insert transaction → insert 2 entries →
  update user balance → update SYSTEM.
- The user's account still uses a pessimistic lock and the domain method `Account.credit`,
  the same path that transfers will use (step 7).
- **Lock order** prevents deadlocks: every operation locks USER accounts first (transfers in
  ascending id order) and touches SYSTEM last. No transaction ever holds SYSTEM while waiting
  for a USER account, so no cycle can form.
- If the statement updates 0 rows (SYSTEM account missing), the service throws
  `IllegalStateException`: a broken installation, not a client error.

## Alternatives considered

- **`SELECT ... FOR UPDATE` on SYSTEM + `Account.debit`:** uniform code, but serializes all
  deposits for the full transaction time.
- **Optimistic locking (`@Version`) on SYSTEM:** every concurrent deposit but one would fail
  and retry; under load this becomes a retry storm on exactly the hottest row.
- **Not materializing the SYSTEM balance** (compute it from the ledger when needed): no hot
  row at all, but it breaks the uniform rule "every `accounts.balance` matches the ledger" and
  makes reconciliation a special case.
- **Several SYSTEM accounts (sharding) or asynchronous aggregation:** what large systems do,
  far beyond what this project needs.

## Consequences

- Deposits for different users run in parallel, contending on SYSTEM only for the moment
  before commit.
- It is still one row: at very high volume it would remain a bottleneck, and the alternatives
  above (sharding, not materializing) would be the next step.
- The bulk `UPDATE` bypasses the persistence context. That is safe because the SYSTEM entity is
  never loaded in the same transaction.
