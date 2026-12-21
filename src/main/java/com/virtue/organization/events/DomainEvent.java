package com.virtue.organization.events;

import java.time.Instant;
import com.virtue.organization.security.CurrentActor;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * The envelope every Virtue service shares.
 *
 * @param eventId the idempotency key consumers deduplicate on
 * @param occurredAt when the action happened; asynchronous delivery makes
 *     receipt time meaningless for an audit trail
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

    /**
     * Attributed to the staff member of the verified session, or to the system
     * when there is none (operator work). The one factory a request path uses, so
     * no call site chooses the actor.
     */
    public static DomainEvent performed(String eventType, UUID tenantId,
            Map<String, Object> payload) {
        return CurrentActor.staffId()
                .map(staffId -> staffAction(eventType, tenantId, staffId, payload))
                .orElseGet(() -> systemAction(eventType, tenantId, payload));
    }

    /** A staff action names its staff member; Audit sets aside one that does not. */
    public static DomainEvent staffAction(String eventType, UUID tenantId, UUID staffId,
            Map<String, Object> payload) {
        Objects.requireNonNull(staffId, "a staff action names its staff member");
        return new DomainEvent(UUID.randomUUID(), eventType, 1, tenantId, Instant.now(),
                ActorType.STAFF, staffId, payload);
    }

    /** An operator's action on a gym: neither who nor why travels to the gym's trail. */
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
