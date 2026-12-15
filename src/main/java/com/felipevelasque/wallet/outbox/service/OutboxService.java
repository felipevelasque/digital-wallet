package com.felipevelasque.wallet.outbox.service;

import com.felipevelasque.wallet.outbox.domain.IntegrationEvent;
import com.felipevelasque.wallet.outbox.domain.OutboxEvent;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code MANDATORY}: an event is only recorded inside the transaction of the change it describes,
 * never on its own (ADR 31).
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class OutboxService {

    static final String TRACE_PARENT = "traceparent";

    private final OutboxEventRepository repository;
    private final JsonMapper jsonMapper;
    private final Tracer tracer;
    private final Propagator propagator;
    private final Clock clock;

    OutboxService(OutboxEventRepository repository, JsonMapper jsonMapper, Tracer tracer, Propagator propagator,
            Clock clock) {
        this.repository = repository;
        this.jsonMapper = jsonMapper;
        this.tracer = tracer;
        this.propagator = propagator;
        this.clock = clock;
    }

    public void record(IntegrationEvent event) {
        String payload = jsonMapper.writeValueAsString(event);
        repository.save(OutboxEvent.of(event, payload, currentTraceParent(), clock.instant()));
    }

    /** Saved so the relay can continue this trace later, on another thread (ADR 34). */
    private String currentTraceParent() {
        Span span = tracer.currentSpan();
        if (span == null) {
            return null;
        }
        Map<String, String> carrier = new HashMap<>();
        propagator.inject(span.context(), carrier, Map::put);
        return carrier.get(TRACE_PARENT);
    }
}
