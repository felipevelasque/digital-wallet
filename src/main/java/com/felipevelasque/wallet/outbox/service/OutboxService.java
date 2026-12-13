package com.felipevelasque.wallet.outbox.service;

import com.felipevelasque.wallet.outbox.domain.IntegrationEvent;
import com.felipevelasque.wallet.outbox.domain.OutboxEvent;
import java.time.Clock;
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

    private final OutboxEventRepository repository;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    OutboxService(OutboxEventRepository repository, JsonMapper jsonMapper, Clock clock) {
        this.repository = repository;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    public void record(IntegrationEvent event) {
        repository.save(OutboxEvent.of(event, jsonMapper.writeValueAsString(event), clock.instant()));
    }
}
