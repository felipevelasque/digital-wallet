# 24. Container image and full Compose stack

- **Status:** Accepted
- **Date:** 2026-12-12

## Context

Running the API required Java 21, a Maven build, a `.env` and a separately started database.
Anyone evaluating the project, and any future deployment, needs one reproducible way to run the
whole stack, with an image that is small, rebuilds quickly and does not run as root.

## Decision

- **Multi-stage `Dockerfile`:**
  - build stage `eclipse-temurin:21-jdk-alpine` runs the Maven Wrapper (same Maven version as
    local builds); `pom.xml` and `.mvn` are copied before `src`, and `dependency:go-offline`
    runs in its own layer, with a BuildKit cache mount for `~/.m2`, so a code change does not
    download dependencies again;
  - runtime stage `eclipse-temurin:21-jre-alpine`: a JRE only, no compiler, no Maven, no sources.
- **Layered jar:** `java -Djarmode=tools -jar application.jar extract --layers` splits the Spring
  Boot jar into dependencies (~67 MB), loader, snapshot dependencies and application (~115 kB),
  copied least-changing first. A code change replaces only the application layer.
- **Non-root:** the process runs as the system user `wallet`. A compromised process does not get
  root inside the container.
- **Tests do not run in the image build** (`-DskipTests`): they need Docker for Testcontainers and
  run in CI (step 11c). The image is built only from code that CI tested.
- `HEALTHCHECK` on `/actuator/health` with the `wget` already in the Alpine image (no extra
  package); `-XX:MaxRAMPercentage=75` sizes the heap from the container's memory limit.
- **`.dockerignore`** keeps `.env`, `.git`, `target`, IDE files and docs out of the build context,
  so secrets cannot end up in an image layer.
- **Compose** gains the `api` service: `depends_on` with `condition: service_healthy` (Flyway
  would fail against a database that is still starting), database URL `postgres:5432` (the
  service name on the Compose network), and `JWT_SECRET` from `.env` with `${JWT_SECRET:?...}`, so
  Compose stops with a clear message instead of starting an API that refuses to boot (ADR 14).
- `docker compose up -d --build` starts everything; `docker compose up -d postgres` keeps the
  previous workflow of running the API from the IDE. The `wallet-postgres` container name and
  port 5432 did not change.
- Verified by starting the stack and running register, login, deposit, transfer, idempotent
  replay, insufficient balance, statement and Swagger against the container.

## Alternatives considered

- **Cloud Native Buildpacks** (`./mvnw spring-boot:build-image`): good images with no Dockerfile,
  layering and a non-root user included. Not chosen because every step of a Dockerfile is visible
  and reviewable, and the build stays independent of the builder image.
- **Copying a locally built jar into a single-stage image:** simpler, but depends on the
  developer's machine and JDK; the multi-stage build is reproducible anywhere Docker runs.
- **Distroless or jlink-custom JRE:** smaller and with fewer packages, but no shell for debugging
  and more build complexity. A reasonable next step for production.
- **Debian/Ubuntu-based Temurin images:** glibc instead of musl and wider compatibility, but
  larger. The API has no native dependencies, so Alpine works.
- **Compose profiles to keep the API out of the default `up`:** keeps `docker compose up`
  database-only, but the main goal is "one command runs the project".

## Consequences

- Anyone with Docker runs the project with `cp .env.example .env`, a generated `JWT_SECRET`, and
  `docker compose up -d --build`.
- The database credentials in Compose are development values; production would take them, like
  `JWT_SECRET`, from the environment or a secrets manager.
- The image tag is `digital-wallet:local`. Publishing to a registry with version tags belongs
  with deployment (Phase 3).
- The image is about 420 MB, mostly the JRE base; distroless or jlink would reduce it.
