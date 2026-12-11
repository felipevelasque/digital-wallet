# 15. The ledger service is the single writer of entries and balances

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

[ADR 4](0004-double-entry-ledger.md) and [ADR 5](0005-materialized-balance.md) require that
every money movement writes one DEBIT and one CREDIT of the same amount and updates the
materialized balances in the same database transaction. If deposits, transfers and future
reversals each wrote entries and balances their own way, one forgotten line would break the
books, and the bug would only show up in a reconciliation.

## Decision

- **Double entry by construction.** `LedgerTransaction` (header) and `LedgerEntry` (lines) are
  JPA entities marked `@org.hibernate.annotations.Immutable`. A `LedgerTransaction` can only be
  created through factory methods (`deposit(...)`, later `transfer(...)`); its constructor always
  creates exactly one DEBIT on the source and one CREDIT on the destination, with the same amount,
  and both are saved by cascade. A half transaction cannot be built.
- **The domain guards the amount:** positive, at most 2 decimal places, stored with scale 2,
  never rounded (`RoundingMode.UNNECESSARY`). The API validates the same rules first; the
  domain check protects the ledger from any other caller.
- **Balances change only through domain methods:** `Account.credit(amount)` and
  `Account.debit(amount)`. `debit` throws `InsufficientBalanceException`
  (422, `INSUFFICIENT_BALANCE`) for USER accounts; the database CHECK remains the last line of
  defense ([ADR 7](0007-database-enforced-invariants.md)).
- **`LedgerService` is the only writer.** It is annotated with
  `@Transactional(propagation = MANDATORY)`: it fails with `IllegalTransactionStateException` if
  no transaction is open. The caller (`DepositService`, later `TransferService`) owns the
  transaction, so the ledger write and anything else it does (the idempotency key in step 8)
  commit or roll back together.
- **`LedgerTransactionRepository` is package-private**, in the same package as `LedgerService`,
  so no other class can even inject it. The compiler enforces part of the rule.
- **Locking is the ledger's job.** `LedgerService` loads the account with
  `SELECT ... FOR UPDATE` (`@Lock(PESSIMISTIC_WRITE)`). Callers pass only the account id,
  obtained with an id-only query: if the entity were already in the persistence context,
  Hibernate would lock the row but keep the old balance in memory (a stale read leading to a
  lost update).

## Alternatives considered

- **Each feature service writes its own entries:** less indirection, but the double-entry and
  balance rules would be repeated in several places.
- **`Propagation.REQUIRED` (the default) in the ledger:** works, but silently opens a
  transaction of its own when called without one, hiding the bug of a caller that should have
  grouped more work in the same transaction.
- **Database triggers that update the balance on insert into `ledger_entries`:** guarantees the
  update even for manual SQL, but moves business logic into PL/pgSQL, harder to test and to read.
- **Enforcing module boundaries with Spring Modulith or ArchUnit:** stronger than
  package-private (e.g. "only `ledger` may call `Account.credit`"). Not adopted yet to keep the
  project lean; a candidate for later.

## Consequences

- Deposits, transfers and reversals reuse the same path, tested once.
- `Account.credit/debit` are still public Java methods; the rule "only the ledger calls them" is
  a convention, documented here and verified by the reconciliation test (step 10).
- Callers must remember to open a transaction; forgetting it fails fast, at the first test.
