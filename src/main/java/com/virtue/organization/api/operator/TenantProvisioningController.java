package com.virtue.organization.api.operator;

import com.virtue.organization.domain.tenant.Slug;
import com.virtue.organization.domain.tenant.Tenant;
import com.virtue.organization.domain.tenant.TenantProvisioningService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Served on the operator port, which carries no tenant context and authenticates
 * with a static credential rather than a staff session.
 */
@RestController
@RequestMapping("/operator/v1/tenants")
public class TenantProvisioningController {

    private final TenantProvisioningService provisioning;

    public TenantProvisioningController(TenantProvisioningService provisioning) {
        this.provisioning = provisioning;
    }

    @PostMapping
    public ResponseEntity<TenantProvisioningResponse> provision(
            @Valid @RequestBody ProvisionTenantRequest request) {
        Tenant tenant = provisioning.provision(
                new Slug(request.slug()), request.name(), request.email(), request.phone(),
                request.currency(), request.timezone(), request.enrollmentFee());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(TenantProvisioningResponse.of(tenant));
    }

    @GetMapping("/{tenantId}")
    public TenantProvisioningResponse progress(@PathVariable UUID tenantId) {
        return TenantProvisioningResponse.of(provisioning.get(tenantId));
    }

    @PostMapping("/{tenantId}/subscription")
    public TenantProvisioningResponse markSubscribed(@PathVariable UUID tenantId) {
        return TenantProvisioningResponse.of(provisioning.markSubscribed(tenantId));
    }

    @PutMapping("/{tenantId}/owner")
    public TenantProvisioningResponse assignOwner(@PathVariable UUID tenantId,
            @Valid @RequestBody AssignOwnerRequest request) {
        return TenantProvisioningResponse.of(provisioning.assignOwner(tenantId, request.staffId()));
    }

    @PostMapping("/{tenantId}/complete")
    public TenantProvisioningResponse complete(@PathVariable UUID tenantId) {
        return TenantProvisioningResponse.of(provisioning.complete(tenantId));
    }

    @PostMapping("/{tenantId}/suspend")
    public TenantProvisioningResponse suspend(@PathVariable UUID tenantId) {
        return TenantProvisioningResponse.of(provisioning.suspend(tenantId));
    }

    @PostMapping("/{tenantId}/reactivate")
    public TenantProvisioningResponse reactivate(@PathVariable UUID tenantId) {
        return TenantProvisioningResponse.of(provisioning.reactivate(tenantId));
    }
}
