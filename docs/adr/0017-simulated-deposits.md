# 17. Simulated deposits with a per-operation limit

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

A real wallet receives money from outside (a Pix from a bank, a boleto, a card), confirmed by a
payment provider. This project has no such integration, but users need money in their accounts
to test transfers.

## Decision

- `POST /api/v1/deposits` `{amount, description}` → `201 Created` with the ledger transaction id,
  the amount, the description and the account balance right after the deposit.
- The account comes from the token (`sub`), never from the body or the URL: a user can only
  deposit into their own account. Customers and merchants may both deposit.
- The deposit is **simulated**: it is recorded as money arriving from the SYSTEM account, with
  no external confirmation.
- `amount` is validated with Bean Validation: required, positive, at most 2 decimal places
  (`@Digits(fraction = 2)`), at most **10,000.00** per deposit (`@DecimalMax`). Invalid input →
  `400 VALIDATION_ERROR` and nothing is recorded. Amounts with fractions of a cent are rejected,
  never rounded. `description` is optional, up to 255 characters.
- No `Location` header: there is no `GET /deposits/{id}` yet; the movement will appear in the
  statement (step 9).

## Alternatives considered

- **Seeding balances directly in the database:** bypasses the ledger, which is exactly what
  the ledger exists to prevent.
- **An admin-only deposit endpoint:** more realistic, but needs an admin role and user, which
  adds scope without teaching anything new for Phase 1.
- **A simulated payment provider with asynchronous confirmation (deposit PENDING → COMPLETED):**
  planned in spirit for Phase 3 (external authorizer, outbox).

## Consequences

- Any authenticated user can create money, up to the limit per call. Acceptable for a portfolio
  project; documented under "known limitations" in the README.
- Retrying a deposit after a timeout can credit twice until idempotency keys exist (step 8).
- The limit is per operation, not per day; daily limits are a Phase 2 business rule.
