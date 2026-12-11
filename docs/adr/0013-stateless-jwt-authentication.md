# 13. Stateless authentication with JWT (HS256)

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

API clients (the future React front-end, tests, other tools) need to authenticate on every
request. The API should scale horizontally without sharing session state between instances.

## Decision

- `POST /api/v1/auth/login` checks e-mail and password and returns a short-lived **JWT access
  token** (1 hour), in the shape of an OAuth 2.0 token response
  (`accessToken`, `tokenType`, `expiresIn`).
- Clients send it as `Authorization: Bearer <token>`. The server keeps **no session**.
- Tokens are signed with **HMAC-SHA256 (HS256)** and a 256-bit secret.
- Validation uses Spring Security's OAuth2 Resource Server (Nimbus), not a hand-written filter.
  It checks the signature, accepts only HS256, and checks `exp` and `iss`.
- Claims: `iss`, `sub` (user id), `iat`, `exp`, `roles` (`CUSTOMER` or `MERCHANT`, mapped to
  `ROLE_CUSTOMER` / `ROLE_MERCHANT`). **No personal data** (e-mail, CPF): a JWT is signed,
  not encrypted, and anyone holding it can read it.
- Endpoints identify the user from the token (`/accounts/me`), never from an id in the URL,
  which prevents IDOR (reading other users' data by changing an id).
- Login errors are identical for "unknown e-mail" and "wrong password" (`401 INVALID_CREDENTIALS`),
  and unknown e-mails still run a BCrypt comparison against a dummy hash so the response time
  does not reveal which e-mails exist (user enumeration).
- 401 and 403 responses use the same Problem Details format as every other error, and 401
  includes `WWW-Authenticate: Bearer`.
- CSRF protection is disabled: it defends cookie-based sessions, and this API uses no cookies.

## Alternatives considered

- **Server-side sessions (cookie + `JSESSIONID`):** easy revocation, but needs sticky
  sessions or a shared store (e.g. Redis) to scale, and brings CSRF concerns.
- **RS256 (private/public key pair):** the right choice when *other* services must verify tokens
  without being able to issue them. Here a single application issues and verifies its own
  tokens, so a shared secret is simpler. Switching later only changes `JwtConfig`.
- **A custom `OncePerRequestFilter` with the jjwt library:** common in tutorials, but it
  re-implements validation that Spring Security already provides and tests.
- **Refresh tokens:** better user experience, but extra endpoints and storage. Not needed yet.

## Consequences

- Any instance can validate any token; no shared session store.
- A token cannot be revoked before it expires; the short lifetime (1 hour) limits the damage.
  Logout happens on the client by discarding the token.
- Not yet addressed: rate limiting of login attempts (brute force), which would typically live
  in an API gateway or a filter such as Bucket4j.
