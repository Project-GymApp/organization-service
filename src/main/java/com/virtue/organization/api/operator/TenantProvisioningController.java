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
 * The operator surface: provisioning, served on a port of its own.
 *
 * <p>No tenant context exists for these calls — provisioning happens before a
 * tenant can be authenticated against. Authentication is the static operator
 * credential checked by the filter on that port, which also refuses any staff
 * session token whatever permissions it carries.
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

    /**
     * Records the owner. Refused with 503 until People exists to confirm the
     * person — feature 003.
     */
    @PutMapping("/{tenantId}/owner")
    public TenantProvisioningResponse assignOwner(@PathVariable UUID tenantId,
            @Valid @RequestBody AssignOwnerRequest request) {
        return TenantProvisioningResponse.of(provisioning.assignOwner(tenantId, request.staffId()));
    }

    /** Finishes provisioning. Refuses while the tenant has no owner. */
    @PostMapping("/{tenantId}/complete")
    public TenantProvisioningResponse complete(@PathVariable UUID tenantId) {
        return TenantProvisioningResponse.of(provisioning.complete(tenantId));
    }
}
