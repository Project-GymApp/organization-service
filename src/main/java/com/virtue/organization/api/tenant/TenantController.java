package com.virtue.organization.api.tenant;

import com.virtue.organization.domain.tenant.Tenant;
import com.virtue.organization.domain.tenant.TenantIdentityService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The gym's own record. Short code, status and provisioning state are read-only
 * here; changing them belongs to the operator surface.
 */
@RestController
@RequestMapping("/api/v1/tenant")
public class TenantController {

    private final TenantIdentityService identity;

    public TenantController(TenantIdentityService identity) {
        this.identity = identity;
    }

    public record Update(String name, String logoKey, @Email String email, String phone) {
    }

    public record TenantResponse(String tenantId, String slug, String name, String logoKey,
            String email, String phone, String status) {

        static TenantResponse of(Tenant tenant) {
            return new TenantResponse(tenant.getId().toString(), tenant.getSlug(),
                    tenant.getName(), tenant.getLogoKey(), tenant.getEmail(), tenant.getPhone(),
                    tenant.getStatus().name());
        }
    }

    @GetMapping
    @PreAuthorize("hasAuthority('tenant.read')")
    public TenantResponse get() {
        return TenantResponse.of(identity.current());
    }

    @PatchMapping
    @PreAuthorize("hasAuthority('tenant.update')")
    public TenantResponse update(@Valid @RequestBody Update request) {
        return TenantResponse.of(identity.update(request.name(), request.logoKey(),
                request.email(), request.phone()));
    }
}
