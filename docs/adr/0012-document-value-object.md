# 12. CPF/CNPJ as a domain value object

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

Users are identified by a Brazilian tax id: a CPF for customers, a CNPJ for merchants.
Invalid documents must be rejected, and the rule depends on the user type. Since July 2026
new CNPJs can be **alphanumeric** (letters in the first 12 positions).

## Decision

`Document` is an immutable value object (a Java `record`) in the domain:

- It normalizes input (removes `.`, `-`, `/`, uppercases) and validates check digits
  (modulo 11) in its constructor, so an invalid `Document` cannot exist.
- It supports numeric CPFs and both numeric and alphanumeric CNPJs (each character is
  worth its ASCII code minus 48).
- `User.register(...)` enforces "customer needs a CPF, merchant needs a CNPJ".
- `toString()` masks a CPF (`***.982.247-**`): a CPF is personal data under the LGPD and
  must not appear in logs. A CNPJ identifies a company and is shown formatted.
- A JPA `AttributeConverter` stores it as a plain string.

Bean Validation in the request only checks the shape (present, max length); the domain
rules return `422 INVALID_DOCUMENT`.

## Alternatives considered

- **Hibernate Validator `@CPF` / `@CNPJ` annotations:** convenient, but they validate a
  single field and cannot express "CPF *or* CNPJ depending on the user type". They would
  also keep the rule in the web layer instead of the domain.
- **Plain `String` field:** any code could create a user with an invalid or unformatted document.

## Consequences

- The rule is unit-tested without Spring, in milliseconds.
- Every `Document` in the system is known to be valid and normalized.
- We own about 60 lines of check-digit code, covered by tests (including the official
  alphanumeric CNPJ example).
