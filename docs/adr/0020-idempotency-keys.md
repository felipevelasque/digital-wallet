# 20. Idempotency keys stored in the same transaction

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

A client that sends a transfer and gets no answer (timeout, dropped connection, app killed)
cannot know whether the money moved. If it retries, the payment may happen twice; if it does
not, it may never happen. Money-moving `POST` requests need a way to be retried safely.

## Decision

- `POST /api/v1/deposits` and `POST /api/v1/transfers` **require** an `Idempotency-Key` header
  (the IETF "Idempotency-Key HTTP header" draft, also used by Stripe). Missing →
  `400 IDEMPOTENCY_KEY_REQUIRED`; longer than 255 characters or not printable ASCII →
  `400 INVALID_IDEMPOTENCY_KEY`. Clients are expected to send a UUID per logical operation.
- Keys are stored in `idempotency_keys` (migration V3), **scoped per user**:
  primary key `(user_id, idempotency_key)`.
- **Same database transaction as the operation** (`IdempotencyService`, `Propagation.MANDATORY`):
  1. `INSERT ... ON CONFLICT DO NOTHING` claims the key, with a SHA-256 fingerprint of the request;
  2. if the insert won, the operation runs and the response body is saved in the same row;
  3. if the key already existed: same fingerprint → the stored response is returned with
     `Idempotent-Replayed: true` and the same status (201, and `Location` for transfers);
     different fingerprint → `422 IDEMPOTENCY_KEY_REUSED`.
- **Concurrent duplicates** need no extra lock: the second `INSERT` waits on the primary key until
  the first transaction finishes. If it committed, the second replays its response; if it rolled
  back, the second runs normally. A test fires 10 identical requests at once and checks that the
  money moves exactly once.
- **Only successful operations are stored.** An error (insufficient balance, unknown payee...)
  rolls back the whole transaction, key included, so a retry is evaluated again. A client may
  retry an insufficient-balance transfer after a deposit with the same key, and it succeeds.
- **The fingerprint covers the operation name and the parsed request** (serialized by Jackson),
  not the raw bytes: JSON whitespace and field order do not matter, and the same key cannot be
  reused on another endpoint. Numbers written differently (`10` and `10.00`) count as different
  requests.
- **Deviation from the step-8 plan:** the planned `response_status` column was dropped. Only
  successful responses are stored, and the status of a success is fixed per endpoint (201), so the
  column would always hold the same value.

## Alternatives considered

- **Saving the key after the operation, in a separate transaction:** a crash between the two
  leaves money moved and no key, and two concurrent duplicates both move money.
- **Redis with `SET NX` and a TTL:** fast and expires keys automatically, but a second store that
  can disagree with the database (the key saved and the transfer rolled back, or the reverse).
  Same-transaction storage in PostgreSQL makes them agree by construction.
- **Storing error responses as well** (Stripe does): a retry would always see the first answer.
  Not adopted, because a business error here leaves nothing to protect, and re-evaluating is
  more useful to the client (e.g. after a deposit).
- **A servlet filter that hashes the raw body:** works for any endpoint, but runs outside the
  service transaction, which is exactly what makes this design correct.
- **Optional header:** friendlier, but a client that forgets it gets no protection on exactly the
  requests where duplicates cost money.

## Consequences

- A retried deposit or transfer never moves money twice, even when the duplicates arrive at the
  same time.
- Every money-moving request costs one extra insert and one extra update.
- Keys are kept indefinitely. In production, a scheduled job would delete keys older than 24
  hours (the usual retention), after which the same key would be accepted as new.
- A duplicate that waits on the key holds a database connection while it waits, at most as
  long as the first transaction (bounded by the 3 s lock timeout, ADR 18).
