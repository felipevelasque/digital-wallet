# 21. Keyset (cursor) pagination for the account statement

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

The statement lists an account's ledger entries, newest first. The ledger is append-only and
grows forever, and new entries arrive at the top of the list while a client is paging through
it. The step-9 plan proposed `?page=0&size=20` (offset pagination).

Offset pagination has two problems here:

- **Shifting pages:** an entry created between two requests pushes every row down by one, so
  the next page repeats an entry the client already saw (or, with deletions, skips one).
- **Cost grows with depth:** `OFFSET 100000` makes PostgreSQL read and discard 100,000 index
  entries before returning 20.

## Decision

- `GET /api/v1/accounts/me/statement?cursor=<opaque>&size=20` with **keyset pagination**.
  This replaces the offset plan of step 9.
- **Order:** `created_at DESC, id DESC`. The entry id breaks ties between entries with the same
  timestamp, so the order is total and no entry is skipped or repeated.
- **The cursor** is the `(created_at, id)` of the last entry of the page, Base64URL-encoded. It is
  opaque to clients: they pass back `nextCursor` and never build one. Malformed →
  `400 INVALID_CURSOR`.
- **The query** uses a row-value comparison, `(created_at, id) < (:createdAt, :entryId)`, which
  PostgreSQL resolves as a range on the existing index
  `idx_ledger_entries_account_created (account_id, created_at DESC, id DESC)` (checked with
  `EXPLAIN`: it is an `Index Cond`, not a `Filter`). The equivalent
  `a < x OR (a = x AND b < y)` was rejected because the planner applies it as a filter.
- **`size + 1` rows are fetched:** the extra row says whether there is a next page, without a
  `COUNT(*)`. `nextCursor` is `null` on the last page.
- **`size`:** default 20, between 1 and 100 (`400 VALIDATION_ERROR`, same shape as body
  validation errors).
- **Response:** our own `StatementResponse(entries, nextCursor)`, not Spring's `Page`, so the
  contract does not change with the framework.
- Each entry has the transaction id, type, direction, amount, description and time. No data
  about the other party: `GET /api/v1/transfers/{id}` returns it, with its own access check.
- `ledger_entries` is read through a package-private `Repository` (not `JpaRepository`) behind
  `LedgerService`, so only the declared read queries exist and ADR 15 still holds.
- New feature package `statement`, which depends on `account` and `ledger`; putting it in
  `account` would create a cycle with `ledger`, which already depends on `account`.

## Alternatives considered

- **Offset pagination (`page`/`size`)**, the original plan: simpler and allows "page 3 of 10",
  but repeats entries while new ones arrive and slows down with depth. A `COUNT(*)` for the total
  would also grow with the ledger.
- **Spring Data `Window`/`ScrollPosition`:** keyset support built into Spring Data, but it ties
  the cursor format and the query to the framework. Two explicit queries are easy to read and to
  defend.
- **Signed or encrypted cursor:** not needed for safety, because the query is always scoped to
  the account from the token; a forged cursor only moves inside the caller's own statement.
- **Running balance per entry:** useful in a bank statement, but needs either a window function
  over the whole history or a stored column; left for a later step.

## Consequences

- Pages are stable while new entries arrive, and every page costs the same, however deep.
- No total count and no jumping to an arbitrary page: only "next". Enough for a statement or an
  infinite scroll in a mobile app.
- The cursor carries the internal entry id (Base64, not hidden), which reveals roughly how many
  entries exist in the whole system. Acceptable for this project; an encrypted cursor would
  remove it.
- Moving backwards (previous page) would need a second cursor direction; clients keep the
  cursors they already used instead.
