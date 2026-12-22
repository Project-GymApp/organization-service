package com.virtue.organization.api.tenant;

import com.virtue.organization.domain.configuration.Configuration;
import com.virtue.organization.domain.configuration.ConfigurationService;
import com.virtue.organization.domain.page.GymPageService;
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

@RestController
@RequestMapping("/api/v1/tenant")
public class TenantController {

    private final TenantIdentityService identity;
    private final ConfigurationService configuration;
    private final GymPageService pages;

    public TenantController(TenantIdentityService identity, ConfigurationService configuration,
            GymPageService pages) {
        this.identity = identity;
        this.configuration = configuration;
        this.pages = pages;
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

    public record ContextResponse(String slug, String name, String logo, String currency,
            String timezone, String whatsapp, String phone) {

        static ContextResponse of(Tenant tenant, Configuration configuration, String whatsapp) {
            return new ContextResponse(tenant.getSlug(), tenant.getName(), null,
                    configuration.getCurrency(), configuration.getTimezone(), whatsapp, tenant.getPhone());
        }
    }

    @GetMapping("/context")
    public ResponseEntity<ContextResponse> context() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePrivate())
                .body(ContextResponse.of(identity.current(), configuration.current(),
                        pages.whatsapp().orElse(null)));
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
