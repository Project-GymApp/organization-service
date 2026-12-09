package com.virtue.organization.domain.tenant;

import com.virtue.organization.domain.DomainException;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TenantLookupService {

    private final TenantRepository tenants;

    public TenantLookupService(TenantRepository tenants) {
        this.tenants = tenants;
    }

    @Transactional(readOnly = true)
    public Tenant byId(UUID tenantId) {
        return tenants.findById(tenantId).orElseThrow(() -> DomainException.notFound("The gym"));
    }

    @Transactional(readOnly = true)
    public Tenant bySlug(String slug) {
        return tenants.findBySlugIgnoringCase(slug).orElseThrow(() -> DomainException.notFound("The gym"));
    }
}
