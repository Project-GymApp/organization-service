package com.virtue.organization.api.operator;

import com.virtue.organization.domain.configuration.Configuration;
import com.virtue.organization.domain.tenant.ProvisioningState;
import com.virtue.organization.domain.tenant.SuspensionCause;
import com.virtue.organization.domain.tenant.TenantDetail;
import com.virtue.organization.domain.tenant.TenantStatus;
import com.virtue.organization.domain.tenant.TenantSuspension;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Nothing of the gym's clients, staff, sales or payments. */
public record TenantDetailResponse(
        UUID tenantId,
        String slug,
        String name,
        TenantStatus status,
        ProvisioningState provisioningState,
        boolean usable,
        String email,
        String phone,
        String currency,
        String timezone,
        Instant createdAt,
        List<SuspensionCause> openCauses,
        List<Suspension> suspensions) {

    /** Who is null for cause SUBSCRIPTION, and for what was done from the server. */
    public record Suspension(SuspensionCause cause, String reason, Instant openedAt, UUID openedBy,
            Instant closedAt, UUID closedBy) {

        static Suspension of(TenantSuspension s) {
            return new Suspension(s.getCause(), s.getReason(), s.getOpenedAt(), s.getOpenedByOperatorId(),
                    s.getClosedAt(), s.getClosedByOperatorId());
        }
    }

    public static TenantDetailResponse of(TenantDetail detail) {
        var tenant = detail.tenant();
        return new TenantDetailResponse(tenant.getId(), tenant.getSlug(), tenant.getName(), tenant.getStatus(),
                tenant.getProvisioningState(), tenant.isUsable(), tenant.getEmail(), tenant.getPhone(),
                detail.configuration().map(Configuration::getCurrency).orElse(null),
                detail.configuration().map(Configuration::getTimezone).orElse(null),
                tenant.getCreatedAt(),
                detail.suspensions().stream().filter(s -> s.getClosedAt() == null)
                        .map(TenantSuspension::getCause).toList(),
                detail.suspensions().stream().map(Suspension::of).toList());
    }
}
