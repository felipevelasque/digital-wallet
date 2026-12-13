package com.felipevelasque.wallet.notification.config;

import com.felipevelasque.wallet.transfer.event.TransferEvents;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;
import tools.jackson.core.JacksonException;

@Configuration
class NotificationConfig {

    static final String DEAD_LETTER_SUFFIX = ".DLT";

    /** Same partition count as the source topic: a failed record keeps its partition number. */
    @Bean
    NewTopic transferEventsDeadLetterTopic() {
        return TopicBuilder.name(TransferEvents.TOPIC + DEAD_LETTER_SUFFIX).partitions(3).replicas(1).build();
    }

    /**
     * Three attempts, one second apart, then the record goes to the dead letter topic, so one bad
     * message does not block its partition (ADR 32). A malformed message fails the same way every
     * time and goes there at once.
     */
    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaOperations<?, ?> kafkaOperations) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaOperations,
                (record, ex) -> new TopicPartition(record.topic() + DEAD_LETTER_SUFFIX, record.partition()));
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, new FixedBackOff(1000, 2));
        handler.addNotRetryableExceptions(IllegalArgumentException.class, JacksonException.class);
        return handler;
    }
}
