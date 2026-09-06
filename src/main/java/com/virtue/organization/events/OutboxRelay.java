package com.virtue.organization.events;

import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Drains the outbox to RabbitMQ.
 *
 * <p>Delivery is at-least-once by construction: a crash between publishing and
 * marking the row published causes redelivery. That is why every consumer
 * deduplicates on the event id (001 FR-244) — the alternative, marking first,
 * would lose events instead, and losing an audit record breaks Constitution VII.
 *
 * <p>Nothing here consumes these events yet: Auth arrives in 004 and Audit in
 * 005. The relay is built now anyway because this service is responsible for
 * establishing the pattern the rest of the platform copies, and a relay that has
 * never run is an untested intention rather than a pattern.
 */
@Component
@ConditionalOnProperty(name = "virtue.outbox.relay.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    static final String EXCHANGE = "virtue.organization";

    private final OutboxRepository repository;
    private final RabbitTemplate rabbitTemplate;
    private final int batchSize;
    private final int maxAttempts;

    public OutboxRelay(OutboxRepository repository, RabbitTemplate rabbitTemplate,
            @Value("${virtue.outbox.relay.batch-size:100}") int batchSize,
            @Value("${virtue.outbox.relay.max-attempts:10}") int maxAttempts) {
        this.repository = repository;
        this.rabbitTemplate = rabbitTemplate;
        this.batchSize = batchSize;
        this.maxAttempts = maxAttempts;
    }

    @Scheduled(fixedDelayString = "${virtue.outbox.relay.poll-interval:5s}")
    @Transactional
    public void drain() {
        List<OutboxRecord> pending =
                repository.findByPublishedAtIsNullOrderByOccurredAtAsc(Limit.of(batchSize));
        for (OutboxRecord record : pending) {
            if (record.getAttempts() >= maxAttempts) {
                // Left unpublished and visible rather than dropped: an event
                // that cannot be delivered is an operational problem to see,
                // not one to hide.
                continue;
            }
            try {
                rabbitTemplate.convertAndSend(EXCHANGE, record.getEventType(), record.getPayload());
                record.markPublished(Instant.now());
            } catch (RuntimeException e) {
                record.recordAttempt();
                log.warn("Could not publish outbox event {} ({}), attempt {}",
                        record.getId(), record.getEventType(), record.getAttempts(), e);
            }
        }
    }
}
