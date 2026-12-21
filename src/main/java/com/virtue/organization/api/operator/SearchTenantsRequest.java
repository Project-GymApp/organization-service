package com.virtue.organization.api.operator;

import com.virtue.organization.domain.tenant.TenantStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** Every field is optional; an empty list of gyms matches nothing. */
public record SearchTenantsRequest(
        @Size(min = 1, max = 120) String text,
        TenantStatus status,
        @Size(max = 5000) List<@NotNull UUID> tenantIds,
        String cursor,
        Integer limit) {

    public SearchTenantsRequest {
        text = text == null ? null : text.strip();
    }
}
