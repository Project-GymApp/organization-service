package com.virtue.organization.domain.tenant;

import com.virtue.organization.domain.DomainException;
import com.virtue.organization.client.people.PeopleClient;
import com.virtue.organization.client.people.StaffSummary;
import com.virtue.organization.client.subscription.SubscriptionClient;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Completes a gym, and is the only way to: no route completes one without an
 * active subscription. Every call to another service is made here, before the
 * write, so no transaction holds a connection while a peer answers.
 */
@Service
public class TenantCompletionService {

    private final TenantProvisioningService provisioning;
    private final PeopleClient people;
    private final SubscriptionClient subscriptions;

    public TenantCompletionService(TenantProvisioningService provisioning, PeopleClient people,
            SubscriptionClient subscriptions) {
        this.provisioning = provisioning;
        this.people = people;
        this.subscriptions = subscriptions;
    }

    /** Assigns the owner and completes. A repeat on a complete gym changes nothing. */
    public Tenant completeWithOwner(UUID tenantId, UUID ownerStaffId) {
        Tenant tenant = provisioning.get(tenantId);
        if (tenant.getProvisioningState() == ProvisioningState.COMPLETE) {
            return tenant;
        }
        StaffSummary staff = people.confirmActiveStaff(tenantId, ownerStaffId)
                .filter(StaffSummary::active)
                .orElseThrow(() -> DomainException.ruleViolated("That person is not active staff of this gym."));
        requireSubscription(tenantId);
        return provisioning.completeWithOwner(tenantId, staff.userId());
    }

    /** The operator's complete: the owner was assigned earlier, by hand. */
    public Tenant complete(UUID tenantId) {
        Tenant tenant = provisioning.get(tenantId);
        if (tenant.getProvisioningState() == ProvisioningState.COMPLETE) {
            return tenant;
        }
        if (tenant.getOwnerUserId() == null) {
            // The same refusal the domain gives, before spending a call on it.
            return provisioning.complete(tenantId);
        }
        requireSubscription(tenantId);
        return provisioning.complete(tenantId);
    }

    private void requireSubscription(UUID tenantId) {
        if (!subscriptions.isActive(tenantId)) {
            throw DomainException.subscriptionMissing();
        }
    }
}
