package com.virtue.organization.api.tenant;

import com.virtue.organization.domain.configuration.Configuration;
import com.virtue.organization.domain.configuration.ConfigurationService;
import com.virtue.organization.domain.tenant.Tenant;
import com.virtue.organization.domain.tenant.TenantIdentityService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import java.time.Duration;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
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
    private final ConfigurationService configuration;

    public TenantController(TenantIdentityService identity, ConfigurationService configuration) {
        this.identity = identity;
        this.configuration = configuration;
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

    /** What every screen of a staff client needs to name the gym and format money and dates. */
    public record ContextResponse(String slug, String name, String logo, String currency,
            String timezone) {

        static ContextResponse of(Tenant tenant, Configuration configuration) {
            // No logo address exists until file storage is decided; logoKey is not one.
            return new ContextResponse(tenant.getSlug(), tenant.getName(), null,
                    configuration.getCurrency(), configuration.getTimezone());
        }
    }

    /**
     * Any staff session of the gym, with no permission: a front-desk role may hold
     * neither {@code tenant.read} nor {@code configuration.read}, and a gym must not be
     * able to break its own screens by removing them.
     */
    @GetMapping("/context")
    public ResponseEntity<ContextResponse> context() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePrivate())
                .body(ContextResponse.of(identity.current(), configuration.current()));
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
