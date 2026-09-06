package com.virtue.organization.events;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * A topic exchange per producing service, with the event type as the routing
 * key, per 001. Consumers declare their own durable queues and bindings, so this
 * service neither knows nor cares who listens.
 */
@Configuration
@EnableScheduling
public class EventingConfig {

    @Bean
    public TopicExchange organizationExchange() {
        return new TopicExchange(OutboxRelay.EXCHANGE, true, false);
    }
}
