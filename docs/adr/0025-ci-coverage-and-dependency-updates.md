# 25. Continuous integration, coverage gate and automated dependency updates

- **Status:** Accepted
- **Date:** 2026-12-12

## Context

Until now `./mvnw verify` ran only when the developer remembered to run it, the Docker image was
built only by hand, nobody measured which code the tests exercise, and dependency updates and
security advisories depended on someone checking.

## Decision

- **GitHub Actions** (`.github/workflows/ci.yml`) on every push and pull request to `main`:
  Temurin 21 with the Maven cache, `./mvnw -B verify` (all unit and Testcontainers integration
  tests, since the Ubuntu runner has Docker), the JaCoCo report uploaded as an artifact (kept 14
  days, also when the build fails), and `docker build` to prove the Dockerfile still works.
  - `permissions: contents: read`: the workflow cannot change the repository.
  - Actions pinned to a **commit SHA** with the version in a comment. A tag such as `v4` can be
    moved to other code by whoever controls the action (the `tj-actions/changed-files` compromise
    in 2025 did exactly that); a SHA cannot. This is GitHub's own hardening recommendation.
  - `concurrency` with `cancel-in-progress`, so a newer push cancels an obsolete run, and a
    20-minute timeout.
- **JaCoCo 0.8.16** writes a report to `target/site/jacoco` on every `verify`, and a **coverage
  gate** fails the build below **90% of lines and 80% of branches** (whole project). Coverage when
  the gate was added: 97.2% lines, 89.8% branches. The gate is a floor that catches a silent drop,
  not a target: high coverage does not prove the tests are good (the sabotage checks of ADR 22
  do), and a target near 100% pushes people toward tests that assert nothing.
  - The surefire `argLine` became `@{argLine} -javaagent:...`: a plain value replaced the JaCoCo
    agent set by `prepare-agent` and coverage would read 0%.
  - Checked that the gate bites: with a 99% minimum the build failed.
- **Dependabot** (`.github/dependabot.yml`), weekly, for Maven, GitHub Actions, the Dockerfile
  base images and the Compose images. Minor and patch Maven updates are grouped into one PR, and
  all action updates into another; major versions arrive alone because they may need code
  changes. Every PR runs through CI. Dependabot security alerts are independent of this file.

## Alternatives considered

- **Pinning actions by tag (`@v4`):** less noise in the file, but trusts whoever can move the tag.
- **No coverage gate, report only:** nothing stops coverage from eroding one PR at a time.
- **Per-class or per-package thresholds:** finer, but noisy for DTOs and the main class; the
  whole-project floor is enough at this size.
- **Codecov or SonarCloud:** coverage history and PR comments, but an external service with its
  own token and account; the JaCoCo artifact covers what this project needs.
- **Renovate instead of Dependabot:** more configurable, but an external app; Dependabot is built
  into GitHub and enough here.
- **Running the tests inside `docker build`:** would need Docker-in-Docker for Testcontainers;
  the CI job already tests the same code before building the image.

## Consequences

- A change that breaks a test, lowers coverage below the floor or breaks the Dockerfile shows a
  failed check on the commit or PR.
- The private repository spends GitHub Actions minutes from the free quota (about 3 to 4 minutes
  per run).
- Dependabot will open PRs regularly, including moving Spring Boot to the next minor version;
  springdoc must move to its matching line in the same PR (ADR 23), which the grouped Maven PR
  allows. Merging them stays a human decision.
- The gate values are reviewed if a legitimate change makes them too tight; they are never
  lowered just to make a PR pass.
