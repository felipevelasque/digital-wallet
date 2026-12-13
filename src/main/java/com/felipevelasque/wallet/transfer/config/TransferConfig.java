package com.felipevelasque.wallet.transfer.config;

import com.felipevelasque.wallet.transfer.event.TransferEvents;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
@EnableConfigurationProperties(TransferProperties.class)
class TransferConfig {

    /**
     * Partitions cap how many consumers of one group work in parallel. One replica fits the single
     * local broker; a production cluster would use 3 (ADR 30).
     */
    @Bean
    NewTopic transferEventsTopic() {
        return TopicBuilder.name(TransferEvents.TOPIC).partitions(3).replicas(1).build();
    }
}
