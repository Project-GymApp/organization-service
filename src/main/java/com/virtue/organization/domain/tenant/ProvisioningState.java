package com.virtue.organization.domain.tenant;

/**
 * How far provisioning has progressed (spec FR-006).
 *
 * <p>Advances one way only, and each step is idempotent, so an interrupted
 * sequence resumes rather than duplicating. There is no rollback and no
 * compensation: an incomplete tenant is simply unusable until the sequence
 * finishes (spec FR-013).
 */
public enum ProvisioningState {

    /** Tenant and configuration exist. The tenant has no owner and cannot be used. */
    TENANT_CREATED,

    /** A subscription has been attached. */
    SUBSCRIBED,

    /** An owner has been confirmed and recorded. Requires People, which is feature 003. */
    OWNER_ASSIGNED,

    /** Provisioning finished. Only now may a session be issued for the tenant. */
    COMPLETE;

    public boolean canAdvanceTo(ProvisioningState next) {
        return next.ordinal() == this.ordinal() + 1;
    }

    public boolean isAtLeast(ProvisioningState other) {
        return this.ordinal() >= other.ordinal();
    }
}
