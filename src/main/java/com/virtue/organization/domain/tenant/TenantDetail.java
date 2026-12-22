package com.virtue.organization.domain.tenant;

import com.virtue.organization.domain.configuration.Configuration;
import java.util.List;
import java.util.Optional;

public record TenantDetail(Tenant tenant, Optional<Configuration> configuration,
        List<TenantSuspension> suspensions) {
}
