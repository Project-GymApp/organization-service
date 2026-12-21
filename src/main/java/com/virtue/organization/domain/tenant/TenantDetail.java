package com.virtue.organization.domain.tenant;

import com.virtue.organization.domain.configuration.Configuration;
import java.util.List;
import java.util.Optional;

/** A gym as Virtue sees it; the settings are absent while it is being set up without them. */
public record TenantDetail(Tenant tenant, Optional<Configuration> configuration,
        List<TenantSuspension> suspensions) {
}
