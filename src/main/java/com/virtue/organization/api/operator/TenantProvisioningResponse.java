package com.virtue.organization.api.operator;

import com.virtue.organization.domain.tenant.Tenant;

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
