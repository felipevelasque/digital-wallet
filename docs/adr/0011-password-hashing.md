# 11. Password hashing with Spring's delegating encoder (BCrypt)

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

Passwords must never be stored in a recoverable form. If the database leaks, attackers
should need a very long time per password to crack it.

## Decision

Use `PasswordEncoderFactories.createDelegatingPasswordEncoder()`, Spring Security's recommended
encoder. It currently hashes with **BCrypt** (adaptive, salted, deliberately slow) and stores
the algorithm as a prefix: `{bcrypt}$2a$10$...`.

- Passwords are 8 to 72 characters; BCrypt only uses the first 72 bytes.
- The domain (`User`) only ever receives the hash, never the plain password.
- The request DTO overrides `toString()` so a password never ends up in logs.
- Responses never include the hash.

## Alternatives considered

- **A plain `BCryptPasswordEncoder`:** works, but changing the algorithm later would
  require migrating every stored hash at once.
- **SHA-256 or MD5:** fast hashes are designed to be fast, which helps attackers try
  billions of guesses per second. Rejected.
- **Argon2:** stronger and the modern recommendation, but it needs an extra library
  (Bouncy Castle). The delegating encoder lets us adopt it later without breaking existing logins.

## Consequences

- Hashing costs about 100 ms by design; this only affects registration and login.
- Algorithms can be upgraded over time: each stored hash says how it must be checked.
