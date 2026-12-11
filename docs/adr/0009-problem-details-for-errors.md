# 9. Problem Details (RFC 9457) for errors

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

API clients need errors in one predictable format, and responses must never leak
internals such as stack traces or SQL messages.

## Decision

All errors use Problem Details (`application/problem+json`, RFC 9457), produced by a single
`@RestControllerAdvice` that extends Spring's `ResponseEntityExceptionHandler`. Two extension
fields are added: `code`, a stable machine-readable identifier (e.g. `INSUFFICIENT_BALANCE`),
and `timestamp`.

Domain exceptions carry a code but know nothing about HTTP; the handler maps them:

| Exception | Status |
|---|---|
| `ResourceNotFoundException` | 404 |
| `ConflictException` | 409 |
| `BusinessRuleException` | 422 |
| Bean Validation failure | 400, with one entry per invalid field |
| Anything unexpected | 500 with a generic message; details go only to the log |

The API locale is fixed to English, so validation messages are identical on every machine.

## Alternatives considered

- **A custom error JSON:** works, but reinvents a standard that clients and tools already understand.
- **A distinct `type` URI per problem:** recommended by the RFC, but it requires hosting
  documentation at those URIs. The `code` field gives clients the same stable identifier.

## Consequences

- One error format for the whole API, including Spring's own errors.
- Clients branch on `code`, not on the human-readable `detail`.
- The domain stays independent of the web layer.
