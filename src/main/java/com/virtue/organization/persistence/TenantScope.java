package com.virtue.organization.persistence;

import com.virtue.organization.security.TenantContext;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Adopts a tenant part-way through a transaction.
 *
 * <p>Needed only on the surfaces that begin with no tenant context: provisioning,
 * which creates the tenant whose configuration it then inserts, and an operator
 * reading one gym's settings. The row-level security policies would hide both.
 *
 * <p>Everything else gets its scope from the verified token before its
 * transaction begins and must never call this.
 */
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
