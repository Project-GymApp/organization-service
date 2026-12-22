package com.virtue.organization.persistence;

import com.virtue.organization.security.TenantContext;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class TenantScope {

    private final EntityManager entityManager;

    public TenantScope(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public void adopt(UUID tenantId) {
        entityManager
                .createNativeQuery("SELECT set_config('virtue.tenant_id', :tenantId, true)")
                .setParameter("tenantId", tenantId.toString())
                .getSingleResult();
        TenantContext.set(tenantId);
    }
}
