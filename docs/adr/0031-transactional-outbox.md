# 31. Transactional outbox with a polling publisher

- **Status:** Accepted
- **Date:** 2026-12-13

## Context

A transfer commits in PostgreSQL; its event goes to Kafka (ADR 30). No transaction covers both:

- commit, then publish: a crash or a Kafka outage in between loses the event, and the payee is
  never notified;
- publish, then commit: if the commit fails (insufficient balance found late, lock timeout), an
  event for a transfer that never happened is already out.

This is the dual-write problem. Distributed transactions (XA / two-phase commit) are not
supported by Kafka and are avoided anyway for their cost and failure modes.

## Decision

- **Outbox table** `outbox_events` (migration V7): `id` (UUID v7), `aggregate_type`,
  `aggregate_id`, `event_type`, `topic`, `payload` (`jsonb`), `occurred_at`, `published_at`
  (NULL while pending), with a partial index on the pending rows.
- **Same transaction as the change:** `TransferService` calls `OutboxService.record(...)` right
  after the ledger write, for `transfer.completed.v1` (in `move`) and `transfer.reversed.v1`
  (in `undo`). `OutboxService` is `MANDATORY`, like the ledger (ADR 15): an event cannot be
  recorded outside the transaction of its change. A rollback removes the event with everything
  else; an idempotent replay (ADR 20) does not run the operation and records nothing.
- **Events are integration events:** records (`TransferCompleted`, `TransferReversed`) that
  implement `IntegrationEvent` (type, topic, aggregate). Only their components go into the
  payload. They are a public contract: an incompatible change is a new version (`.v2`), never an
  edit of `.v1`.
- **Polling publisher** (`OutboxRelay`): every 500 ms (`app.outbox.relay.interval`), in its own
  transaction:
  1. `SELECT ... FOR UPDATE SKIP LOCKED` up to 100 pending events, oldest first;
  2. send them all, keyed by aggregate id, with `event-id` and `event-type` headers;
  3. wait for Kafka's acknowledgement of the whole batch (15 s at most);
  4. set `published_at` and commit.
  If any send fails or times out, the transaction rolls back and every event in the batch stays
  pending for the next run; the relay logs one warning. A full batch is followed immediately by
  the next one.
- `SKIP LOCKED` lets several API instances run the relay at once: each takes different rows,
  none waits, none publishes an event another one holds.
- **Delivery is at least once.** A crash after Kafka's acknowledgement and before the commit
  publishes the batch again. Consumers deduplicate by event id (ADR 32).

## Alternatives considered

- **Publish after commit (`@TransactionalEventListener(AFTER_COMMIT)`):** simple, but the event
  lives only in memory between the commit and the send; a crash or a Kafka outage loses it.
- **Change data capture with Debezium:** reads the PostgreSQL write-ahead log, so there is no
  polling and lower latency. It needs Kafka Connect, a replication slot and its own operations;
  too much for this project. The table shape is compatible with Debezium's outbox router if it
  is ever adopted.
- **Kafka transactions:** they make Kafka writes atomic among themselves, not with PostgreSQL.
- **Delete rows once published:** smaller table, but loses the audit trail of what was sent and
  when.

## Consequences

- Events reach Kafka up to about half a second after the commit; nothing in the transfer waits
  for Kafka, and a Kafka outage does not block transfers.
- Row locks on a batch are held while the relay waits for Kafka (5 to 15 s in the worst case).
  They block only other relays, which skip those rows, never transfers, which only insert.
- Order is kept per aggregate: one relay sends a batch in `occurred_at` order through one
  idempotent producer. Two relays could interleave events of the same transfer only if they ran
  in the same instant; completion and reversal are separate requests, so in practice they are
  seconds apart.
- Published rows accumulate. A cleanup job (for example, delete published rows older than 7 days)
  is listed as a known limitation.
- Polling costs one indexed query every 500 ms when there is nothing to send.
