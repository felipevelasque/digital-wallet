package com.felipevelasque.wallet.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.support.ProducerListener;

@Configuration
class KafkaConfig {

    /**
     * Replaces Spring Kafka's default, which logs every failed record with its payload at ERROR.
     * Callers handle send failures themselves (the outbox relay logs one line and retries).
     */
    @Bean
    ProducerListener<Object, Object> producerListener() {
        return new ProducerListener<>() {
        };
    }
}
