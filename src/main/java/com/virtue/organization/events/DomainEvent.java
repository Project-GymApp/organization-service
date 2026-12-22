package com.virtue.organization.events;

import java.time.Instant;
import com.virtue.organization.security.CurrentActor;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record DomainEvent(
        UUID eventId,
        String eventType,
        int eventVersion,
        UUID tenantId,
        Instant occurredAt,
        ActorType actorType,
        UUID actorStaffId,
        Map<String, Object> payload) {

    public static DomainEvent performed(String eventType, UUID tenantId,
            Map<String, Object> payload) {
        return CurrentActor.staffId()
                .map(staffId -> staffAction(eventType, tenantId, staffId, payload))
                .orElseGet(() -> systemAction(eventType, tenantId, payload));
    }

    public static DomainEvent staffAction(String eventType, UUID tenantId, UUID staffId,
            Map<String, Object> payload) {
        Objects.requireNonNull(staffId, "a staff action names its staff member");
        return new DomainEvent(UUID.randomUUID(), eventType, 1, tenantId, Instant.now(),
                ActorType.STAFF, staffId, payload);
    }

    public static DomainEvent virtueAction(String eventType, UUID tenantId,
            Map<String, Object> payload) {
        return new DomainEvent(UUID.randomUUID(), eventType, 1, tenantId, Instant.now(),
                ActorType.VIRTUE, null, payload);
    }

    public static DomainEvent systemAction(String eventType, UUID tenantId,
            Map<String, Object> payload) {
        return new DomainEvent(UUID.randomUUID(), eventType, 1, tenantId, Instant.now(),
                ActorType.SYSTEM, null, payload);
    }
}
