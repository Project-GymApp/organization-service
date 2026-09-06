package com.virtue.organization.domain.tenant;

/** A tenant is never deleted; it moves between these (spec FR-005). */
public enum TenantStatus {
    PROVISIONING,
    ACTIVE,
    SUSPENDED
}
