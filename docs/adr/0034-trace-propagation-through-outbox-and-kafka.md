# 34. Trace propagation through the outbox and Kafka

- **Status:** Accepted
- **Date:** 2026-12-14

## Context

With tracing (ADR 33), an HTTP request has one trace. But a transfer's event leaves through the
outbox (ADR 31): the relay publishes it later, on a scheduler thread, inside a trace of its own.
The Kafka send and the notification consumer would then belong to the relay's trace, and the
link between "this request" and "this notification" would be lost exactly where an
asynchronous flow is hardest to debug.

## Decision

- **Save the trace context with the event:** migration V9 adds `outbox_events.trace_parent`.
  `OutboxService.record(...)` writes the W3C `traceparent` of the current span (through
  Micrometer's `Propagator`, not by building the string by hand). NULL outside a trace.
- **Continue it in the relay:** for each event with a `trace_parent`, `OutboxRelay` opens a
  `wallet.outbox.publish` observation with a `ReceiverContext` whose carrier is the saved
  header. A receiver observation takes its parent from the carrier and not from the scheduler's
  current observation, so the send joins the request's trace.
- **Kafka observation on** (`spring.kafka.template.observation-enabled`,
  `spring.kafka.listener.observation-enabled`): the producer writes `traceparent` into the record
  headers and the listener continues it, so the consumer's log lines carry the same `traceId`.
- **Never in the payload:** the trace context is infrastructure metadata. It travels as a column
  and a Kafka header, next to `event-id`; the payload stays the public contract (ADR 31).
- `TracingIntegrationTest` sends a known `traceparent`, then checks the outbox row, the Kafka
  record header and the consumer's log line all carry its trace id, and the payload does not.

## Alternatives considered

- **Leave the relay's own trace:** simplest, but it cuts the flow in two at the point where a
  link is most needed.
- **Put the trace id inside the event payload:** mixes infrastructure into the contract and
  forces every consumer to read it by hand.
- **Copy the stored `traceparent` straight into the record header:** works with Kafka
  observation off, but skips the producer span and bypasses the instrumentation Spring Kafka
  already provides.
- **Make the stored span current with `Tracer.withSpan`:** Micrometer's tracing handlers take
  the parent from the current *observation* (here, the scheduled task) before the current span,
  so the send could still land in the relay's trace. An observation of our own is the supported
  way to set the parent.

## Consequences

- One `traceId` covers HTTP request → transfer → outbox → Kafka → notification, even when the
  relay publishes minutes later after a Kafka outage.
- `wallet.outbox.publish` also produces a timer metric (publish latency per event).
- Events recorded before V9 have no `trace_parent` and are published in the relay's trace.
