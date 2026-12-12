# 23. Code-first OpenAPI documentation with springdoc

- **Status:** Accepted
- **Date:** 2026-12-12

## Context

Clients (and reviewers of this project) need to know which endpoints exist, what they accept,
which errors they return and how to authenticate, and they need to try them without writing a
client first. Hand-written documentation drifts from the code as soon as the code changes.

## Decision

- **springdoc-openapi** (`springdoc-openapi-starter-webmvc-ui`) generates an OpenAPI 3.1
  document at `/v3/api-docs` from the controllers, and serves Swagger UI at `/swagger-ui.html`.
- **Version 3.1.1.** springdoc follows Spring Boot's minor versions: the 3.1.x line is built
  against Boot 4.1 (our version) and 3.2.x against Boot 4.2. Checked in the published POMs before
  choosing, and pinned in the `springdoc.version` property.
- **Security mirrors `SecurityConfig`:** a global HTTP bearer (JWT) requirement, so the UI's
  Authorize button applies the token to every call; `AuthController` opts out with an empty
  `@SecurityRequirements`. `/v3/api-docs/**`, `/swagger-ui/**` and `/swagger-ui.html` are public.
- **What the generator cannot infer is declared:** `@ApiResponse` for 201 (methods returning
  `ResponseEntity` are documented as 200), the `Idempotent-Replayed` header, and the
  `Idempotency-Key` header as required (it is `required = false` in Spring only so that
  `IdempotencyKey` can answer with its own error code). Each error status lists its stable codes
  (e.g. `422: INSUFFICIENT_BALANCE, SELF_TRANSFER, ...`).
- **One `Problem` schema for every error**, attached by an `OpenApiCustomizer` instead of being
  repeated in each annotation. It also adds `401` to every operation that needs a token and `400`
  to every operation with input. Two springdoc behaviours had to be worked around, both caught by
  `OpenApiIntegrationTest`:
  - springdoc copies the method's success type into every `@ApiResponse`, so the customizer
    replaces the content of every non-2xx response;
  - springdoc drops unreferenced schemas before customizers run, so the `Problem` schema is
    registered inside the customizer, or every error would point to a missing schema.
- `springdoc.default-produces-media-type: application/json`, otherwise every response is
  documented as `*/*`.
- `OpenApiIntegrationTest` asserts the exact list of paths, the security rules, the required
  idempotency header, the 201 status and the Problem schema, so the build breaks if the document
  stops matching the API.

## Alternatives considered

- **Contract-first** (write the OpenAPI YAML, generate interfaces with openapi-generator): best
  when several teams agree on a contract before coding, but for one team and one API it adds a
  build step and generated code to keep in sync. Code-first cannot drift from the controllers.
- **Spring REST Docs:** documentation produced by passing tests, accurate by construction, but no
  interactive UI and much more test code per endpoint.
- **No documentation, only the README:** fine for a few endpoints, but no schemas and no way to
  try the API.
- **`@ApiResponse` with full `@Content` on every error:** explicit, but repeats the same schema
  dozens of times; the customizer keeps the controllers readable.

## Consequences

- The API can be explored and called from the browser: log in, Authorize, then any endpoint.
- Controllers carry some springdoc annotations (`@Tag`, `@ApiResponse`, `@Parameter`); business
  code stays free of them.
- The documentation is public. In production it would usually be disabled
  (`springdoc.api-docs.enabled=false`, `springdoc.swagger-ui.enabled=false`) or put behind
  authentication, since it maps the whole attack surface.
- Upgrading Spring Boot's minor version requires moving springdoc to the matching line.
