package com.virtue.organization.api.operator;

import com.virtue.organization.domain.tenant.Slug;
import com.virtue.organization.domain.tenant.Tenant;
import com.virtue.organization.domain.tenant.TenantCompletionService;
import com.virtue.organization.domain.tenant.TenantDirectory;
import com.virtue.organization.domain.tenant.TenantProvisioningService;
import com.virtue.organization.domain.tenant.TenantSuspensionService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Served on the operator port, which carries no tenant context and authenticates
 * an operator of Virtue or the server itself, never a staff session.
 */
@RestController
@RequestMapping("/operator/v1/tenants")
public class TenantProvisioningController {

    private final TenantProvisioningService provisioning;
    private final TenantCompletionService completion;
    private final TenantSuspensionService suspensions;
    private final TenantDirectory directory;

    public TenantProvisioningController(TenantProvisioningService provisioning,
            TenantCompletionService completion, TenantSuspensionService suspensions,
            TenantDirectory directory) {
        this.provisioning = provisioning;
        this.completion = completion;
        this.suspensions = suspensions;
        this.directory = directory;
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

    @PutMapping("/{tenantId}/owner")
    public TenantProvisioningResponse assignOwner(@PathVariable UUID tenantId,
            @Valid @RequestBody AssignOwnerRequest request) {
        return TenantProvisioningResponse.of(provisioning.assignOwner(tenantId, request.staffId()));
    }

    @PostMapping("/{tenantId}/complete")
    public TenantProvisioningResponse complete(@PathVariable UUID tenantId) {
        return TenantProvisioningResponse.of(completion.complete(tenantId));
    }

    @PostMapping("/{tenantId}/suspend")
    public TenantDetailResponse suspend(@PathVariable UUID tenantId,
            @Valid @RequestBody SuspendTenantRequest request) {
        suspensions.suspend(tenantId, request.reason());
        return TenantDetailResponse.of(directory.detail(tenantId));
    }

    @PostMapping("/{tenantId}/reactivate")
    public TenantDetailResponse reactivate(@PathVariable UUID tenantId) {
        suspensions.reactivate(tenantId);
        return TenantDetailResponse.of(directory.detail(tenantId));
    }
}
