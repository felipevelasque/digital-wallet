# 27. Transfer entity with a status machine, separate from the ledger

- **Status:** Accepted
- **Date:** 2026-12-12

## Context

Phase 2 adds transfer statuses (`PENDING`, `AUTHORIZED`, `COMPLETED`, `FAILED`, `REVERSED`),
reversals and daily limits. Until now a transfer *was* its `LedgerTransaction`: the id returned
by `POST /api/v1/transfers` was the ledger transaction id, and `GET /api/v1/transfers/{id}` read
the ledger.

A status changes over time, but the ledger is append-only: triggers reject `UPDATE` (ADR 7). A
status column cannot live there. Also, a transfer will exist before any money moves: in Phase 3
an external authorizer answers asynchronously, so a transfer can be `PENDING` or `FAILED` with no
ledger rows at all.

Today nothing makes a transfer wait: it is authorized and completed inside one database
transaction. Only `COMPLETED` is reachable through the API; `REVERSED` comes with the reversal
step, and `PENDING`, `AUTHORIZED` and `FAILED` become visible with the Phase 3 authorizer. The
project owner chose to model all five now, so the Phase 3 work changes the flow, not the model.

## Decision

- New table `transfers` (migration V4) and entity `Transfer` in the `transfer` feature: payer
  and payee accounts, amount, description, `status`, `ledger_transaction_id`, `failure_reason`,
  `created_at`, `updated_at`. The ledger is unchanged and does not know transfers exist.
- **The status machine lives in the domain.** `TransferStatus.canMoveTo` holds the allowed
  transitions; `Transfer` changes status only through `authorize`, `complete(ledgerTransactionId)`
  and `fail(reason)`, which throw `InvalidTransferStatusException` (409 `INVALID_TRANSFER_STATUS`)
  for any other move:

  ```
  PENDING ──► AUTHORIZED ──► COMPLETED ──► REVERSED
     │             │
     └─────────────┴──► FAILED
  ```

- **The database guards the same invariants:** `status` restricted to the five values;
  `ledger_transaction_id` is set if and only if the status is `COMPLETED` or `REVERSED`;
  `failure_reason` is set if and only if the status is `FAILED`; one ledger transaction backs at
  most one transfer (unique).
- **Today's flow** runs every step in the same transaction: `Transfer.request` (PENDING) →
  `authorize` (the existing checks are the authorization) → `LedgerService.transfer` →
  `complete`. Hibernate writes one row, already `COMPLETED`. A rejected transfer (insufficient
  balance, lock timeout) rolls back as before and leaves no row: `FAILED` is reserved for a
  refusal that must be remembered, such as the authorizer saying no.
- **The transfer id is the transfer's own UUID v7**, not the ledger transaction id. The API
  response gains `status`, `failureReason` and `updatedAt`. `GET /api/v1/transfers/{id}` reads
  `transfers`, still returning 404 to anyone but the payer and payee (ADR 19).
- **Statement entries gain `transferId`** (null for deposits), so a client can open a transfer
  from its statement line. It is resolved with one query per page, not one per entry.
- **Existing transfers are backfilled** by the migration as `COMPLETED`, keeping the ledger
  transaction id as their transfer id, so links and stored idempotent responses stay valid.
- The reconciliation test also checks that every ledger `TRANSFER` belongs to one transfer with
  the same accounts and amount, and that transfers point only to ledger transfers.

## Alternatives considered

- **Status column on `ledger_transactions`:** would require allowing `UPDATE` on the ledger and
  mixes the accounting record with the business process. Rejected.
- **Status as a log of events (event sourcing):** a full audit trail of every transition, but a
  large change for one feature. `created_at`/`updated_at` and the ledger already cover the audit
  needs of this project; a history table can be added if needed.
- **Only the reachable statuses (`COMPLETED`, `REVERSED`), the rest in Phase 3:** avoids statuses
  that today exist only in the model and its tests. It was the initial recommendation; the owner
  chose the full machine now, since Phase 3 will use it, and the transitions are unit-tested.
- **Persisting `FAILED` for business-rule rejections today:** would need a separate transaction
  (the main one rolls back) and adds rows for every bad request. The 4xx response already tells
  the client; it is revisited with the authorizer.
- **Transition rules with a state-machine library (Spring Statemachine):** too heavy for five
  states; a `switch` in an enum is readable and fully tested.
- **Keeping the ledger transaction id as the transfer id:** impossible once a transfer exists
  before its ledger transaction (Phase 3), and a reversal adds a second ledger transaction.

## Consequences

- The ledger stays append-only and unaware of business statuses; transfers can evolve freely.
- The amount and accounts are stored twice (transfer and ledger). The reconciliation test catches
  any divergence.
- `PENDING`, `AUTHORIZED` and `FAILED` are never returned by the API until Phase 3; `FAILED`
  exists only in the domain and its tests until then.
- `statement` now depends on `transfer` (read-only, through `TransferRepository`), adding no cycle.
- Concurrent status changes (two reversals of the same transfer) are not handled yet; the
  reversal step decides how.
