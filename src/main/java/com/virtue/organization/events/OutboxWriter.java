package com.virtue.organization.events;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Appends an event to the outbox.
 *
 * <p>Called from inside the transaction that makes the business change, so the
 * event and the change commit together. If the transaction rolls back no event
 * exists; if it commits the event will be delivered (spec FR-062). Publishing
 * happens afterwards, so a broker outage can never fail a business operation
 * (spec FR-063).
 */
@Component
public class OutboxWriter {

    private final OutboxRepository repository;
    private final ObjectMapper objectMapper;

    public OutboxWriter(OutboxRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    public void append(DomainEvent event) {
        String payload = serialise(Map.of(
                "eventId", event.eventId().toString(),
                "eventType", event.eventType(),
                "eventVersion", event.eventVersion(),
                "tenantId", event.tenantId() == null ? "" : event.tenantId().toString(),
                "occurredAt", event.occurredAt().toString(),
                "actorType", event.actorType().name(),
                "actorStaffId", event.actorStaffId() == null ? "" : event.actorStaffId().toString(),
                "payload", event.payload()));
        repository.save(new OutboxRecord(event.eventId(), event.tenantId(),
                event.eventType(), payload, event.occurredAt()));
    }

    private String serialise(Map<String, Object> envelope) {
        try {
            return objectMapper.writeValueAsString(envelope);
        } catch (JacksonException e) {
            // Failing the business transaction is correct: an event that cannot
            // be serialised would be silently lost, and Constitution VII does
            // not allow an auditable action to go unrecorded.
            throw new IllegalStateException("Could not serialise event " + envelope.get("eventType"), e);
        }
    }
}
