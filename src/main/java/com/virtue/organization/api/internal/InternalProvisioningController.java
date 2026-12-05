package com.virtue.organization.api.internal;

import com.virtue.organization.api.operator.TenantProvisioningResponse;
import com.virtue.organization.domain.tenant.Slug;
import com.virtue.organization.domain.tenant.SuspensionCause;
import com.virtue.organization.domain.tenant.TenantCompletionService;
import com.virtue.organization.domain.tenant.TenantProvisioningService;
import com.virtue.organization.domain.tenant.TenantSuspensionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The service-token forms of the operator's provisioning steps, so Platform
 * Subscription's self sign-up never holds an operator credential. Scopes are
 * enforced in SecurityConfig, one per endpoint.
 */
@RestController
@RequestMapping("/internal/v1/tenants")
public class InternalProvisioningController {

    public record CreateGym(@NotBlank @Size(max = 200) String name, @NotBlank String slug,
            @NotBlank String currency, @NotBlank String timezone, BigDecimal enrollmentFee) {
    }

    public record CompleteGym(@NotNull UUID ownerStaffId) {
    }

    public record Usable(boolean usable) {
    }

    private final TenantProvisioningService provisioning;
    private final TenantCompletionService completion;
    private final TenantSuspensionService suspensions;

    public InternalProvisioningController(TenantProvisioningService provisioning,
            TenantCompletionService completion, TenantSuspensionService suspensions) {
        this.provisioning = provisioning;
        this.completion = completion;
        this.suspensions = suspensions;
    }

    /** 201 on the first call for a key, 200 on a repeat; 409 for a code held by anyone else. */
    @PostMapping
    public ResponseEntity<TenantProvisioningResponse> create(
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 100) String key,
            @Valid @RequestBody CreateGym request) {
        var result = provisioning.provisionForSignup(key, new Slug(request.slug()), request.name(),
                request.currency(), request.timezone(),
                request.enrollmentFee() == null ? BigDecimal.ZERO : request.enrollmentFee());
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(TenantProvisioningResponse.of(result.tenant()));
    }

    @PostMapping("/{tenantId}/complete")
    public TenantProvisioningResponse complete(@PathVariable UUID tenantId,
            @Valid @RequestBody CompleteGym request) {
        return TenantProvisioningResponse.of(completion.completeWithOwner(tenantId, request.ownerStaffId()));
    }

    @PutMapping("/{tenantId}/suspensions/{cause}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void suspend(@PathVariable UUID tenantId, @PathVariable SuspensionCause cause) {
        suspensions.openCause(tenantId, cause);
    }

    @DeleteMapping("/{tenantId}/suspensions/{cause}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void lift(@PathVariable UUID tenantId, @PathVariable SuspensionCause cause) {
        suspensions.closeCause(tenantId, cause);
    }

    @GetMapping("/slug-check/{slug}")
    public Usable slugCheck(@PathVariable String slug) {
        return new Usable(provisioning.slugUsable(slug));
    }
}
