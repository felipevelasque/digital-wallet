# 3. Package by feature, layers inside

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

The code needs an organization that is easy to navigate and that protects the most
sensitive part of the system: only one component may write to the ledger.

## Decision

Top-level packages are business features (`auth`, `user`, `account`, `ledger`, `transfer`,
`deposit`, `idempotency`, plus `common`). Inside each one, the familiar layers:
`controller`, `service`, `domain`, `repository`, `dto`, created only when needed.

Business rules live in the domain classes (e.g. `account.debit(amount)` rejects an
insufficient balance), so they can be unit-tested without Spring or a database.

## Alternatives considered

- **Package by layer** (`controller/`, `service/`, `repository/` at the top): the most
  common layout, but everything is public to everything, so nothing stops a controller
  from writing ledger entries directly. It also scatters one feature across many folders.
- **Full hexagonal / clean architecture** (ports and adapters): isolates the domain
  completely, but doubles the number of interfaces and classes. For an API of this size
  the cost outweighs the benefit.

## Consequences

- One feature = one folder; changes are local.
- Package-private visibility can hide internals (such as the ledger repository).
- The layers inside each feature stay familiar to anyone coming from a layered codebase.
- If one feature ever needs to become a separate service, its boundary already exists.
