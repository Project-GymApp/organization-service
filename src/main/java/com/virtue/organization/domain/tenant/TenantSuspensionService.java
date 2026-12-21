package com.virtue.organization.domain.tenant;

import com.virtue.organization.domain.DomainException;
import com.virtue.organization.events.DomainEvent;
import com.virtue.organization.events.OutboxWriter;
import com.virtue.organization.security.CurrentOperator;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TenantSuspensionService {

    private static final String SUSPENDED = "organization.tenant.suspended";
    private static final String REACTIVATED = "organization.tenant.reactivated";

    private final TenantRepository tenants;
    private final TenantSuspensionRepository suspensions;
    private final OutboxWriter outbox;

    public TenantSuspensionService(TenantRepository tenants, TenantSuspensionRepository suspensions,
            OutboxWriter outbox) {
        this.tenants = tenants;
        this.suspensions = suspensions;
        this.outbox = outbox;
    }

    /** Virtue's suspension: cause OPERATOR, with its reason. Refused rather than repeated. */
    @Transactional
    public void suspend(UUID tenantId, String reason) {
        Tenant tenant = require(tenantId);
        if (tenant.getProvisioningState() != ProvisioningState.COMPLETE) {
            throw conflict(DomainException.Reason.NOT_SUSPENDABLE, "Not suspendable",
                    "The gym is still being set up.");
        }
        if (suspensions.findOpen(tenantId, SuspensionCause.OPERATOR).isPresent()) {
            throw conflict(DomainException.Reason.ALREADY_SUSPENDED, "Already suspended",
                    "Virtue has already suspended the gym.");
        }
        suspensions.saveAndFlush(TenantSuspension.open(tenantId, SuspensionCause.OPERATOR, reason,
                CurrentOperator.id().orElse(null)));
        if (close(tenant)) {
            outbox.append(DomainEvent.virtueAction(SUSPENDED, tenantId, payload(tenant)));
        }
    }

    /** Lifts Virtue's suspension. The gym stays closed while another cause is open. */
    @Transactional
    public void reactivate(UUID tenantId) {
        Tenant tenant = require(tenantId);
        TenantSuspension open = suspensions.findOpen(tenantId, SuspensionCause.OPERATOR)
                .orElseThrow(() -> conflict(DomainException.Reason.NOT_SUSPENDED, "Not suspended",
                        "Virtue has not suspended the gym."));
        open.close(CurrentOperator.id().orElse(null));
        suspensions.saveAndFlush(open);
        if (reopen(tenant)) {
            outbox.append(DomainEvent.virtueAction(REACTIVATED, tenantId, payload(tenant)));
        }
    }

    /**
     * Opens a cause. The gym becomes SUSPENDED, and the event is published, only
     * when it was not already: a second cause on a suspended gym changes nothing
     * anyone downstream can see.
     */
    @Transactional
    public void openCause(UUID tenantId, SuspensionCause cause) {
        Tenant tenant = require(tenantId);
        if (suspensions.findOpen(tenantId, cause).isEmpty()) {
            suspensions.saveAndFlush(TenantSuspension.open(tenantId, cause, null, null));
        }
        if (close(tenant)) {
            outbox.append(DomainEvent.systemAction(SUSPENDED, tenantId, payload(tenant)));
        }
    }

    /** Closes a cause (a record, not a delete). The gym returns to active only when none remains open. */
    @Transactional
    public void closeCause(UUID tenantId, SuspensionCause cause) {
        Tenant tenant = require(tenantId);
        suspensions.findOpen(tenantId, cause).ifPresent(open -> {
            open.close(null);
            suspensions.saveAndFlush(open);
        });
        if (reopen(tenant)) {
            outbox.append(DomainEvent.systemAction(REACTIVATED, tenantId, payload(tenant)));
        }
    }

    /** @return whether that changed anything anyone downstream can see */
    private static boolean close(Tenant tenant) {
        if (tenant.getStatus() == TenantStatus.SUSPENDED) {
            return false;
        }
        tenant.suspend();
        return true;
    }

    private boolean reopen(Tenant tenant) {
        if (tenant.getStatus() != TenantStatus.SUSPENDED || suspensions.countOpen(tenant.getId()) > 0) {
            return false;
        }
        tenant.reactivate();
        return true;
    }

    private static Map<String, Object> payload(Tenant tenant) {
        return Map.of("tenantId", tenant.getId().toString());
    }

    private static DomainException conflict(DomainException.Reason reason, String title, String detail) {
        return new DomainException(reason, title, detail);
    }

    private Tenant require(UUID tenantId) {
        return tenants.findLocked(tenantId).orElseThrow(() -> DomainException.notFound("The gym"));
    }
}
