package com.virtue.organization.api.internal;

import com.virtue.organization.domain.tenant.Tenant;
import com.virtue.organization.domain.tenant.TenantLookupService;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/v1/tenants")
public class InternalTenantController {

    private final TenantLookupService tenants;

    public InternalTenantController(TenantLookupService tenants) {
        this.tenants = tenants;
    }

    public record TenantStatusResponse(String tenantId, String status, String provisioningState,
            boolean usable) {

        static TenantStatusResponse of(Tenant tenant) {
            return new TenantStatusResponse(tenant.getId().toString(), tenant.getStatus().name(),
                    tenant.getProvisioningState().name(), tenant.isUsable());
        }
    }

    public record TenantIdentityResponse(String tenantId, String name, String slug) {
    }

    @GetMapping("/{tenantId}/identity")
    public TenantIdentityResponse identity(@PathVariable UUID tenantId) {
        Tenant tenant = tenants.byId(tenantId);
        return new TenantIdentityResponse(tenant.getId().toString(), tenant.getName(), tenant.getSlug());
    }

    @GetMapping("/{tenantId}/status")
    public TenantStatusResponse status(@PathVariable UUID tenantId) {
        return TenantStatusResponse.of(tenants.byId(tenantId));
    }

    @GetMapping("/by-slug/{slug}")
    public TenantStatusResponse bySlug(@PathVariable String slug) {
        return TenantStatusResponse.of(tenants.bySlug(slug));
    }
}
