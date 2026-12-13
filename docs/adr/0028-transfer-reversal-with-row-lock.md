# 28. Transfer reversal, guarded by a pessimistic lock on the transfer

- **Status:** Accepted
- **Date:** 2026-12-13

## Context

A completed transfer must be able to go back: a wrong amount, a refund from a merchant. The
ledger is append-only (ADR 7), so a reversal cannot edit or delete the original transaction.

Two reversals of the same transfer are an expected situation, not a rare one: a double click,
the app open on two devices. They arrive with different `Idempotency-Key` values, so idempotency
(ADR 20) does not stop them. Without protection, both read `COMPLETED` before either writes
`REVERSED`, and the money goes back twice (a lost update on the status).

## Decision

- `POST /api/v1/transfers/{id}/reversal`, with `Idempotency-Key`, returns `200` with the transfer
  now `REVERSED`. Full reversals only.
- **Only the payee may reverse**, as with a Pix refund (devolução): it is their money that leaves.
  No role check, because merchants refund too. The payer gets `403 ONLY_PAYEE_CAN_REVERSE` (they
  can already see the transfer, so a 403 reveals nothing); anyone else gets `404` (ADR 19).
- **Window:** up to 90 days after the transfer, the Pix refund window, using the injected
  `Clock`. Later → `422 REVERSAL_WINDOW_EXPIRED`.
- **In the ledger:** a new transaction of type `REVERSAL` from the payee to the payer, with the
  same amount, through the same locking as a transfer (ADR 18). If the payee has already spent
  the money → `422 INSUFFICIENT_BALANCE`, and nothing changes.
- **In `transfers`:** `reversal_transaction_id` points to it. Migration V5 adds the column and
  database checks: set if and only if the status is `REVERSED`, unique.
- **Concurrency: the transfer row is locked** with `PESSIMISTIC_WRITE` and the same 3 s timeout
  as the accounts (`503 ACCOUNT_BUSY` on timeout). The second request waits a few milliseconds,
  then reads `REVERSED`, and the status machine refuses it with `409 INVALID_TRANSFER_STATUS`.
- **Lock order:** idempotency key, then the transfer, then both accounts in ascending id order.
  A normal transfer never locks rows of `transfers` (it only inserts), and two reversals of
  different transfers between the same accounts queue on the accounts. No cycle, no deadlock.
- The locking query must be the **first read** of the transfer in the transaction, or Hibernate
  would keep a stale status from the persistence context (same trap as ADR 18's account ids).
- The domain checks everything before any money moves (`checkReversibleBy`: payee, status,
  window), so a refused reversal never locks accounts; `reverse` checks the status again.
- Statement lines of a reversal carry the `transferId` of the transfer they undo.
- Proof: ten concurrent reversals of one transfer let exactly one through. With the lock replaced
  by a plain `findById`, all ten succeeded (R$ 100 back for a R$ 10 transfer), so the test
  catches the bug.

## Alternatives considered

- **Optimistic locking (`@Version`):** correct, but meant for rare conflicts. The second request
  would lock accounts and write the ledger before failing at commit and rolling everything back,
  and it adds a new exception to map. Kept for Phase 3, where the authorizer callback and a
  timeout job may update a `PENDING` transfer without a lock.
- **Conditional update (`UPDATE ... SET status = 'REVERSED' WHERE id = ? AND status = 'COMPLETED'`):**
  as safe as the lock, since the update itself locks the row and PostgreSQL re-checks the `WHERE`
  after waiting. But it moves the transition rule into SQL, and the managed `Transfer` would keep
  a stale status in the persistence context.
- **Relying on the account locks only:** they already serialize the two requests, but only if
  the status is read after them. The natural code reads it first; making safety depend on the
  order of lines would let the bug come back silently.
- **Partial reversals:** Pix allows them, but they need the sum of reversals per transfer and
  another status. Listed as a known limitation.
- **Deleting or flagging the original ledger transaction:** impossible by design (ADR 7), and it
  would erase the history the audit needs.

## Consequences

- Every reversal is visible in the ledger and in both statements; the original stays intact.
- Reconciliation also checks that every ledger `REVERSAL` undoes one `REVERSED` transfer with the
  accounts swapped and the same amount.
- `ForbiddenException` (403) joins the domain exception bases, for "allowed to see, not to act".
- A lock timeout on the transfer is reported as `ACCOUNT_BUSY`, the existing stable code; in
  practice the first request is the one waiting on the accounts.
