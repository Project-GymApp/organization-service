package com.virtue.organization.domain.tenant;

import com.virtue.organization.domain.DomainException;
import com.virtue.organization.events.DomainEvent;
import com.virtue.organization.events.OutboxWriter;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TenantSuspensionService {

    private final TenantRepository tenants;
    private final TenantSuspensionRepository suspensions;
    private final OutboxWriter outbox;

    public TenantSuspensionService(TenantRepository tenants, TenantSuspensionRepository suspensions,
            OutboxWriter outbox) {
        this.tenants = tenants;
        this.suspensions = suspensions;
        this.outbox = outbox;
    }

    /** The operator's suspension: cause OPERATOR. */
    @Transactional
    public Tenant suspend(UUID tenantId) {
        return openCause(tenantId, SuspensionCause.OPERATOR);
    }

    @Transactional
    public Tenant reactivate(UUID tenantId) {
        return closeCause(tenantId, SuspensionCause.OPERATOR);
    }

    /**
     * Opens a cause. The gym becomes SUSPENDED, and the event is published, only
     * when it was not already: a second cause on a suspended gym changes nothing
     * anyone downstream can see.
     */
    @Transactional
    public Tenant openCause(UUID tenantId, SuspensionCause cause) {
        Tenant tenant = require(tenantId);
        if (suspensions.findOpen(tenantId, cause).isEmpty()) {
            suspensions.saveAndFlush(TenantSuspension.open(tenantId, cause));
        }
        if (tenant.getStatus() != TenantStatus.SUSPENDED) {
            tenant.suspend();
            outbox.append(DomainEvent.systemAction("organization.tenant.suspended",
                    tenant.getId(), Map.of("tenantId", tenant.getId().toString())));
        }
        return tenant;
    }

    /** Closes a cause (a record, not a delete). The gym returns to active only when none remains open. */
    @Transactional
    public Tenant closeCause(UUID tenantId, SuspensionCause cause) {
        Tenant tenant = require(tenantId);
        suspensions.findOpen(tenantId, cause).ifPresent(open -> {
            open.close();
            suspensions.saveAndFlush(open);
        });
        if (tenant.getStatus() == TenantStatus.SUSPENDED && suspensions.countOpen(tenantId) == 0) {
            tenant.reactivate();
            outbox.append(DomainEvent.systemAction("organization.tenant.reactivated",
                    tenant.getId(), Map.of("tenantId", tenant.getId().toString())));
        }
        return tenant;
    }

    private Tenant require(UUID tenantId) {
        return tenants.findById(tenantId).orElseThrow(() -> DomainException.notFound("The gym"));
    }
}
