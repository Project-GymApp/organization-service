package com.virtue.organization.security;

import java.util.Optional;
import java.util.UUID;

/**
 * Holds the tenant the current thread is acting for.
 *
 * <p>The value is established once, at the edge, from the verified token's
 * {@code tenant} claim, and never from a path, query or body parameter a caller
 * could set (spec FR-042). Everything downstream reads it from here.
 *
 * <p>Operator work runs with no tenant at all. That is legitimate — provisioning
 * happens before a tenant context can exist — and is why {@link #current()}
 * returns an {@link Optional} rather than throwing.
 */
public final class TenantContext {

    private static final ThreadLocal<UUID> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void set(UUID tenantId) {
        CURRENT.set(tenantId);
    }

    public static Optional<UUID> current() {
        return Optional.ofNullable(CURRENT.get());
    }

    /**
     * @throws IllegalStateException if no tenant is set. Callers that require a
     *     tenant use this so the failure is loud and immediate; the database
     *     policy would refuse them anyway, but a clear error beats an empty result.
     */
    public static UUID require() {
        UUID tenantId = CURRENT.get();
        if (tenantId == null) {
            throw new IllegalStateException("No tenant context established for this thread");
        }
        return tenantId;
    }

    public static void clear() {
        CURRENT.remove();
    }
}
