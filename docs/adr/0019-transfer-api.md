# 19. Transfer API: payee key, roles and visibility

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

A transfer needs to say who pays, who receives and how much, and only the two parties should
be able to read it afterwards. Customers and merchants have different permissions: a merchant
receives payments but does not send money.

## Decision

- `POST /api/v1/transfers` `{payee, amount, description}` → `201 Created` with a `Location`
  header (`/api/v1/transfers/{id}`). The transfer id is the ledger transaction id.
- **The payer comes from the token**, never from the body.
- **`payee` works like a Pix key:** a value containing `@` is an e-mail (case-insensitive),
  anything else must be a valid CPF/CNPJ, with or without punctuation (the `Document` value
  object, [ADR 12](0012-document-value-object.md)). Lookups return only ids, never the whole user.
- **Only customers send:** `@PreAuthorize("hasRole('CUSTOMER')")` on the endpoint, enabled by
  `@EnableMethodSecurity`. A merchant gets `403 FORBIDDEN`. Merchants can receive.
- **Errors:** unknown payee → `404 PAYEE_NOT_FOUND`; malformed CPF/CNPJ → `422 INVALID_DOCUMENT`;
  payer and payee are the same user → `422 SELF_TRANSFER`; not enough money →
  `422 INSUFFICIENT_BALANCE`; invalid amount → `400 VALIDATION_ERROR` (same rules and limit
  as deposits, [ADR 17](0017-simulated-deposits.md)).
- `GET /api/v1/transfers/{id}` is visible **only to the payer and the payee**. Anyone else, a
  deposit id, or an unknown id gets the same `404 TRANSFER_NOT_FOUND`: a 403 would confirm that
  the id exists.
- The response carries no balance, because the payee can read it too.

## Alternatives considered

- **Payee by account id:** simpler, but nobody knows another person's account UUID; Pix-style
  keys are what users actually have.
- **A separate `keyType` field (`EMAIL`, `CPF`, `CNPJ`):** explicit, but redundant: the format
  itself tells them apart, and the `Document` value object already decides CPF vs CNPJ.
- **Checking the role inside the service:** works, but `@PreAuthorize` keeps the access rule
  next to the endpoint and reuses Spring Security's tested machinery and 403 handling.
- **403 for other users' transfers:** more "honest" about the reason, but leaks which ids exist.

## Consequences

- Like Pix, the endpoint reveals whether an e-mail or CPF belongs to a user (404 vs 201). This is
  inherent to paying by key; real systems limit it with rate limiting and anti-fraud rules, not
  covered here (see the note on rate limiting in [ADR 13](0013-stateless-jwt-authentication.md)).
- The response returns account ids, not names. Showing the payee's (masked) name before
  confirming, as banks do, would be a separate "look up key" endpoint.
