package com.virtue.organization.events;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * The event envelope every Virtue service shares (001 contracts/events.md).
 *
 * @param eventId unique, and the idempotency key every consumer deduplicates on
 * @param tenantId null only for platform-global events
 * @param occurredAt when the action happened, not when it was published — Audit
 *     records this, because asynchronous delivery makes receipt time meaningless
 * @param actorStaffId null when actorType is SYSTEM
 */
public record DomainEvent(
        UUID eventId,
        String eventType,
        int eventVersion,
        UUID tenantId,
        Instant occurredAt,
        ActorType actorType,
        UUID actorStaffId,
        Map<String, Object> payload) {

    public static DomainEvent staffAction(String eventType, UUID tenantId, UUID staffId,
            Map<String, Object> payload) {
        return new DomainEvent(UUID.randomUUID(), eventType, 1, tenantId, Instant.now(),
                ActorType.STAFF, staffId, payload);
    }

    public static DomainEvent systemAction(String eventType, UUID tenantId,
            Map<String, Object> payload) {
        return new DomainEvent(UUID.randomUUID(), eventType, 1, tenantId, Instant.now(),
                ActorType.SYSTEM, null, payload);
    }
}
