package com.virtue.organization.api.operator;

import com.virtue.organization.domain.tenant.SuspensionCause;
import com.virtue.organization.domain.tenant.TenantDirectory;
import com.virtue.organization.domain.tenant.TenantStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record TenantSummaryResponse(
        UUID tenantId,
        String slug,
        String name,
        TenantStatus status,
        Instant createdAt,
        List<SuspensionCause> openCauses) {

    public static TenantSummaryResponse of(TenantDirectory.Found found) {
        var tenant = found.tenant();
        return new TenantSummaryResponse(tenant.getId(), tenant.getSlug(), tenant.getName(),
                tenant.getStatus(), tenant.getCreatedAt(), found.openCauses());
    }
}
