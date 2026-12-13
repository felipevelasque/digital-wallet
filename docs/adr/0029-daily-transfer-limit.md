# 29. Daily transfer limit with a locked usage row per account and day

- **Status:** Accepted
- **Date:** 2026-12-13

## Context

Pix banks cap how much a customer can send per day, to limit the damage of fraud or a stolen
phone. The wallet needs the same rule.

The limit has the same concurrency problem as the balance. With R$ 100 left, two concurrent
transfers of R$ 100 each read "R$ 9,900 used", both fit, and R$ 10,100 leaves the account.

Locking the payer's account before checking the limit looks natural, but accounts are locked
inside the ledger in ascending id order (ADR 18). Locking the payer first, in the service, breaks
that order whenever the payer's id is greater than the payee's, and A→B with B→A could deadlock
again.

## Decision

- **Limit:** R$ 10,000.00 per account per day, the same as the largest single transfer,
  configurable as `app.transfer.daily-limit` (validated at startup, `TransferProperties`).
- **Day:** calendar day in `America/Sao_Paulo` (`app.transfer.zone`), as in Pix. In UTC the day
  would turn at 21:00 in Brazil.
- **What counts:** transfers sent, whatever their status except `FAILED`. Deposits do not count.
  A reversal neither consumes the payee's limit nor gives the payer's limit back: the limit
  measures what the payer authorized to send.
- **Storage:** table `daily_transfer_usage (account_id, usage_date, amount_used)` (migration V6),
  one row per account and day, backfilled from existing transfers.
- **Concurrency:** the same pattern as idempotency keys (ADR 20). `INSERT ... ON CONFLICT DO
  NOTHING` creates the day's row, then `SELECT ... FOR UPDATE` (3 s timeout) locks it, and the
  domain decides: `DailyTransferUsage.consume(amount, limit)` throws
  `DailyLimitExceededException` (`422 DAILY_LIMIT_EXCEEDED`, with what is left for the day).
- **Lock order:** idempotency key → the payer's usage row → both accounts in ascending id order.
  Each transfer locks only its own payer's row, so A→B and B→A take different rows and then
  queue on the accounts in the usual order. No cycle.
- **Same database transaction as the transfer** (`MANDATORY`): if the balance is short, the
  consumed limit rolls back with everything else.
- **Same day as the transfer:** the usage day comes from the transfer's own `createdAt`, so a
  transfer at 23:59:59.999 cannot be recorded on one day and counted on the next.
- In the status machine, the limit is part of the authorization: `PENDING` → limit consumed →
  `AUTHORIZED` (ADR 27).
- `GET /api/v1/transfers/daily-limit` returns the day, limit, used and remaining amounts.
- Proof: 20 concurrent transfers of R$ 1,000 against the R$ 10,000 limit (with balance for all)
  let exactly 10 through. With the lock replaced by a plain `findById`, all 20 succeeded.
- Reconciliation checks that each day's usage equals the transfers sent that day, in the same zone.

## Alternatives considered

- **Sum today's transfers under the payer's account lock:** needs the account locked before the
  ledger locks it, which breaks the ascending order of ADR 18 and brings back deadlocks. Summing
  without a lock lets concurrent transfers both fit.
- **Conditional update (`UPDATE ... SET amount_used = amount_used + x WHERE amount_used + x <= limit`):**
  safe and fast, but puts the rule in SQL, the same reason it was turned down for reversals
  (ADR 28).
- **Counter in Redis:** a second store that can disagree with the database (same reason as ADR 20).
- **Rolling 24-hour window:** fairer in theory, but it needs a sum over a sliding range and is not
  how Pix or customers think about "today".
- **Nighttime limit (Pix: R$ 1,000 between 20:00 and 06:00) and per-customer limits:** each needs
  its own bucket or settings and rules for when changes take effect. Listed as known limitations.

## Consequences

- One more row lock per transfer, held for a few milliseconds; transfers from different payers
  never wait on each other's usage row.
- The amount of each transfer is also stored in that day's usage; reconciliation catches any drift.
- The insert that creates the day's row waits without the 3 s timeout if a concurrent transaction
  created it and has not committed. That transaction is short, and the same is true of
  idempotency keys.
- Phase 3 must give the limit back when a `PENDING` transfer becomes `FAILED`.
