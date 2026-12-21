package com.virtue.organization.api.operator;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SuspendTenantRequest(@NotNull @Size(min = 3, max = 500) String reason) {

    public SuspendTenantRequest {
        reason = reason == null ? null : reason.strip();
    }
}
