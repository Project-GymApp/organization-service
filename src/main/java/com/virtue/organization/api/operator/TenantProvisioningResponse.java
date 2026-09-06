package com.virtue.organization.api.operator;

import com.virtue.organization.domain.tenant.Tenant;

/**
 * Provisioning progress. Hand-written rather than the entity serialised, so the
 * published shape stays deliberately narrower than the internal model.
 */
public record TenantProvisioningResponse(
        String tenantId,
        String slug,
        String name,
        String status,
        String provisioningState,
        boolean usable) {

    public static TenantProvisioningResponse of(Tenant tenant) {
        return new TenantProvisioningResponse(
                tenant.getId().toString(),
                tenant.getSlug(),
                tenant.getName(),
                tenant.getStatus().name(),
                tenant.getProvisioningState().name(),
                tenant.isUsable());
    }
}
