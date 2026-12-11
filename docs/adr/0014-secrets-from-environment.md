# 14. Secrets come from the environment and fail fast

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

The JWT signing key is a secret: whoever has it can create valid tokens for any user.
Secrets committed to Git stay in the history forever, even after being removed.

## Decision

- Secrets are read from environment variables (`JWT_SECRET`), following the
  [Twelve-Factor App](https://12factor.net/config) principle of configuration in the environment.
- There is **no default value**. `JwtProperties` is validated at startup: a missing, non-Base64
  or shorter-than-256-bit key stops the application with a clear message (fail fast).
- For local development, `application.yml` imports an optional, git-ignored `.env` file.
  `.env.example` (committed, no real values) documents which variables exist.
- Tests use a fixed key in `src/test/resources/application-test.yml`, valid only for tests.

## Alternatives considered

- **A default secret in `application.yml`:** convenient, but it would be public on GitHub and
  could silently end up in production.
- **A secrets manager (AWS Secrets Manager, Vault):** the production-grade option; it would
  still be exposed to the application as environment variables. Out of scope for now.

## Consequences

- No secret is ever committed.
- A misconfigured deployment fails at startup instead of running insecurely.
- New developers must create `.env` from `.env.example` once.
