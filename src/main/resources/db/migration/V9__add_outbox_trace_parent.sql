-- W3C traceparent of the request that recorded the event (ADR 34). The relay publishes later, on
-- another thread, and continues this trace instead of starting a new one. Infrastructure metadata:
-- it travels as a Kafka header, never inside the payload, which is the public contract (ADR 31).
-- NULL for events recorded outside a trace and for those recorded before this column existed.
ALTER TABLE outbox_events ADD COLUMN trace_parent VARCHAR(100);
