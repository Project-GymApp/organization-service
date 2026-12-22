package com.virtue.organization.domain.tenant;

public enum ProvisioningState {

    TENANT_CREATED,
    SUBSCRIBED,
    OWNER_ASSIGNED,
    COMPLETE;

    public boolean canAdvanceTo(ProvisioningState next) {
        return next.ordinal() == this.ordinal() + 1;
    }

    public boolean isAtLeast(ProvisioningState other) {
        return this.ordinal() >= other.ordinal();
    }
}
