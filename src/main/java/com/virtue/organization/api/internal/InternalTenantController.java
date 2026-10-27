package com.virtue.organization.api.internal;

import com.virtue.organization.api.error.ApiException;
import com.virtue.organization.domain.tenant.Tenant;
import com.virtue.organization.domain.tenant.TenantRepository;
import java.util.UUID;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Contracts C7, C7a and C18, all called by Auth.
 *
 * <p>C7a turns the short code a staff member types into a tenant. Auth converts
 * an unknown code into the same response as invalid credentials, so the sign-in
 * form cannot be used to discover which gyms exist.
 *
 * <p>C18 names the gym a message is from. Auth holds no tenant name, so without
 * it no activation, recovery or password-changed message can be sent (FR-083).
 */
@RestController
@RequestMapping("/internal/v1/tenants")
public class InternalTenantController {

    private final TenantRepository tenants;

    public InternalTenantController(TenantRepository tenants) {
        this.tenants = tenants;
    }

    public record TenantStatusResponse(String tenantId, String status, String provisioningState,
            boolean usable) {

        static TenantStatusResponse of(Tenant tenant) {
            return new TenantStatusResponse(tenant.getId().toString(), tenant.getStatus().name(),
                    tenant.getProvisioningState().name(), tenant.isUsable());
        }
    }

    /** C18: the name and short code only - no contact details, no branding. */
    public record TenantIdentityResponse(String tenantId, String name, String slug) {
    }

    @GetMapping("/{tenantId}/identity")
    @Transactional(readOnly = true)
    public TenantIdentityResponse identity(@PathVariable UUID tenantId) {
        Tenant tenant = tenants.findById(tenantId).orElseThrow(() -> ApiException.notFound("The gym"));
        return new TenantIdentityResponse(tenant.getId().toString(), tenant.getName(), tenant.getSlug());
    }

    @GetMapping("/{tenantId}/status")
    @Transactional(readOnly = true)
    public TenantStatusResponse status(@PathVariable UUID tenantId) {
        return TenantStatusResponse.of(tenants.findById(tenantId)
                .orElseThrow(() -> ApiException.notFound("The gym")));
    }

    @GetMapping("/by-slug/{slug}")
    @Transactional(readOnly = true)
    public TenantStatusResponse bySlug(@PathVariable String slug) {
        return TenantStatusResponse.of(tenants.findBySlugIgnoringCase(slug)
                .orElseThrow(() -> ApiException.notFound("The gym")));
    }
}
