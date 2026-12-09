package com.virtue.organization.domain.tenant;

import com.virtue.organization.domain.DomainException;
import com.virtue.organization.events.DomainEvent;
import com.virtue.organization.events.OutboxWriter;
import com.virtue.organization.security.TenantContext;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The gym's own view of itself: name, logo, contact details.
 *
 * <p>The short code, status and provisioning state are not editable here. A gym
 * cannot rename its short code or change its own status; both belong to the
 * operator surface.
 */
@Service
public class TenantIdentityService {

    private final TenantRepository tenants;
    private final OutboxWriter outbox;

    public TenantIdentityService(TenantRepository tenants, OutboxWriter outbox) {
        this.tenants = tenants;
        this.outbox = outbox;
    }

    @Transactional(readOnly = true)
    public Tenant current() {
        return require();
    }

    @Transactional
    public Tenant update(String name, String logoKey, String email, String phone) {
        Tenant tenant = require();
        List<String> changed = tenant.updateIdentity(name, logoKey, email, phone);
        if (!changed.isEmpty()) {
            outbox.append(DomainEvent.performed("organization.tenant.updated", tenant.getId(),
                    Map.of("tenantId", tenant.getId().toString(), "changedFields", changed)));
        }
        return tenant;
    }

    private Tenant require() {
        return tenants.findById(TenantContext.require())
                .orElseThrow(() -> DomainException.notFound("The gym"));
    }
}
