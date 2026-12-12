# 26. Upgrade to Spring Boot 4.2, Problem Details without `instance`

- **Status:** Accepted
- **Date:** 2026-12-12

## Context

Dependabot's first grouped Maven PR moved Spring Boot from 4.1.3 to 4.2.0 (Spring Framework 7.1),
springdoc-openapi from 3.1.1 to 3.2.1 (the line built for Boot 4.2, ADR 23) and the Maven Wrapper
distribution from 3.9.11 to 3.10.3. CI rejected it: one test expected `instance` in a Problem
Details response, and the field was gone.

Spring Framework 7.1 stopped setting `ProblemDetail.instance` to the request path, on purpose
(listed as a breaking change in its release notes). RFC 9457 defines `instance` as a reference
that identifies one specific occurrence of a problem; a request path is the same for every error
on an endpoint, so it does not qualify. Running the application on 4.2 confirmed that every error
response lost the field; everything else (`code`, `detail`, `status`, `errors`, `timestamp`) was
unchanged.

The same week, a Dependabot PR proposed moving the Docker base image from Java 21 to Java 25,
while the code is compiled for Java 21 (ADR 2).

## Decision

- **Upgrade** to Spring Boot 4.2.0, springdoc-openapi 3.2.1 and Maven 3.10.3 in one change, done
  on `main` by hand, so that the dependency bump, the test and the documentation change together.
  The Dependabot PR closes itself once `main` has these versions.
- **Accept Problem Details without `instance`.** It is not re-added with the request path: that
  is exactly the value the framework and the RFC consider wrong, and the client already knows the
  URL it called. Clients branch on `code` (ADR 9), which did not change. `instance` will come back
  when it can hold a real occurrence identifier, such as the correlation ID planned for Phase 3.
- `GlobalExceptionHandlerTest` now asserts that `instance` is absent. The README example and the
  `Problem` schema in the OpenAPI document no longer show `instance` (nor `type`, which the API has
  never sent, since Spring omits the default `about:blank`).
- **Dependabot ignores major versions of `eclipse-temurin`.** The Java version moves only by
  decision, together with `java.version` in `pom.xml` and an ADR; patch and minor images of
  Java 21 still arrive automatically. The Java 25 image PR is closed.

## Alternatives considered

- **Re-add `instance` with the request path** (in `GlobalExceptionHandler` or an
  `ErrorResponse.Interceptor`): keeps the previous contract and would have let the Dependabot PR
  pass unchanged, but keeps a value the specification considers inadequate.
- **Stay on Spring Boot 4.1:** avoids the change for now, but 4.1 leaves support earlier and the
  gap only grows; the change is small and the repository has no external clients yet.
- **Run on Java 25 while compiling for 21:** works, but the build and production would use
  different Java versions; moving to the next LTS deserves its own decision.

## Consequences

- Error responses no longer carry `instance`. A client that read it would break; none exists yet,
  and the repository is still private.
- springdoc must stay on the line that matches Spring Boot's minor version (ADR 23); Dependabot's
  grouped Maven PR moves both together.
- CI caught an incompatible change in an automatic dependency PR before it reached `main`, which is
  the reason ADR 25 runs every Dependabot PR through the full build.
