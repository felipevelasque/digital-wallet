# 8. Testcontainers instead of an in-memory database

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

Integration tests must prove that SQL, constraints, triggers, locks and Flyway migrations
work. These are exactly the features where databases differ.

## Decision

Integration tests run against a real PostgreSQL 17, the same image used by
`docker-compose.yml`, started by Testcontainers. Spring Boot's `@ServiceConnection` wires
the container into the application with no manual configuration. The Spring test context
(and the container) is cached and shared across test classes.

## Alternatives considered

- **H2 in PostgreSQL mode:** faster to start, but it does not support PL/pgSQL triggers,
  and `SELECT ... FOR UPDATE` and constraint behavior differ. Tests could pass while
  production fails.
- **A shared, manually started database:** tests would depend on machine state.

## Consequences

- High confidence: tests use the production database engine.
- Docker is required to run the test suite (locally and in CI).
- The first run downloads the image; later runs start in a few seconds.
