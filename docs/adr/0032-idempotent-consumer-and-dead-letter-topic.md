# 32. Idempotent consumer and dead letter topic

- **Status:** Accepted
- **Date:** 2026-12-13

## Context

The outbox delivers each event at least once (ADR 31), and Kafka itself redelivers a record when
a consumer crashes before committing its offset. A consumer that acts twice on one event would
notify a customer twice; in a payment consumer it could move money twice.

A record that always fails (malformed JSON, a missing header) would be retried forever and block
every record behind it in its partition.

## Decision

- **Notification consumer** (`notification` package): `@KafkaListener` on
  `wallet.transfer-events`, consumer group `notification-service`. A completed transfer notifies
  the payee ("You received R$ 20.00."); a reversal notifies the payer. Notifications are stored in
  `notifications` (migration V8), not sent: a real push or e-mail provider is out of scope.
- **Idempotent consumer (inbox):** table `processed_events (consumer, event_id)`, primary key on
  both. In one database transaction, `NotificationService.handle`:
  1. claims the event with `INSERT ... ON CONFLICT DO NOTHING` (the same technique as idempotency
     keys, ADR 20); 0 rows means it was already handled, and it returns;
  2. creates the notification.
  Both commit together, so a crash leaves either both or neither. A concurrent redelivery waits on
  the primary key and then sees 0 rows.
- The offset is committed after `handle` returns. Crash before that → redelivery → skipped by
  the claim.
- **Unknown event types** are marked processed and ignored: a producer may add event types before
  consumers know them.
- **Errors:** `DefaultErrorHandler` retries a failing record 3 times, 1 second apart, then
  publishes it to `wallet.transfer-events.DLT` (same partition number) and moves on. Malformed
  JSON and missing or invalid headers are not retried: they would fail the same way every time.
  The claim rolls back with the failed attempt, so a record fixed and replayed from the DLT is
  processed normally.
- The consumer reads the producer's event records (`TransferCompleted`, `TransferReversed`): they
  are the published contract of the `transfer` module. Jackson 3 ignores unknown fields by
  default, so new optional fields do not break the consumer.

## Alternatives considered

- **Unique constraint on `notifications (event_id, account_id)` only:** deduplicates this one
  consumer, but every new consumer would need its own natural key; and an event that creates
  nothing (an unknown type) would not be recorded at all.
- **Exactly-once with Kafka transactions:** covers Kafka-to-Kafka processing only; the side effect
  here is a database write.
- **Non-blocking retry topics (`@RetryableTopic`):** retries without blocking the partition, with
  growing delays. Better for long outages of a dependency, but it creates several topics per
  consumer and can reorder events. Three quick retries then the DLT are enough here.
- **Log and skip failed records:** loses them silently.

## Consequences

- `processed_events` grows with every event; a cleanup job could delete rows older than the
  topic's retention, after which a redelivery is impossible anyway.
- A longer outage of the database sends records to the DLT after about 2 seconds. They are not
  lost, but someone has to replay them; monitoring the DLT is part of step 17 (observability).
- Every future consumer (anti-fraud, accounting) follows the same pattern with its own `consumer`
  name in `processed_events`.
