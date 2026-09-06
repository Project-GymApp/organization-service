package com.virtue.organization.domain.tenant;

import com.virtue.organization.api.error.ApiException;
import com.virtue.organization.api.error.ErrorTypes;
import com.virtue.organization.client.people.PeopleClient;
import com.virtue.organization.client.people.StaffSummary;
import com.virtue.organization.domain.configuration.Configuration;
import com.virtue.organization.domain.configuration.ConfigurationRepository;
import com.virtue.organization.events.DomainEvent;
import com.virtue.organization.events.OutboxWriter;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Provisions gyms, on behalf of Virtue rather than of any tenant.
 *
 * <p>The sequence exists to break a circular dependency: the tenant needs an
 * owner, and the owner is a person inside that tenant. Across a service boundary
 * that cannot be one transaction, so it is a sequence of idempotent steps with no
 * rollback. An interrupted provisioning leaves an unusable tenant, and a retry
 * resumes from where it stopped (spec FR-011 to FR-013).
 */
@Service
public class TenantProvisioningService {

    private final TenantRepository tenants;
    private final ConfigurationRepository configurations;
    private final PeopleClient peopleClient;
    private final OutboxWriter outbox;

    public TenantProvisioningService(TenantRepository tenants,
            ConfigurationRepository configurations, PeopleClient peopleClient, OutboxWriter outbox) {
        this.tenants = tenants;
        this.configurations = configurations;
        this.peopleClient = peopleClient;
        this.outbox = outbox;
    }

    /**
     * Creates the tenant and its configuration together, in one transaction.
     *
     * <p>Idempotent on the short code: provisioning the same gym twice returns the
     * existing tenant rather than failing or duplicating, so a retry after a
     * timeout is safe (spec FR-012, FR-015).
     */
    @Transactional
    public Tenant provision(Slug slug, String name, String email, String phone,
            String currency, String timezone, BigDecimal enrollmentFee) {
        Optional<Tenant> existing = tenants.findBySlugIgnoringCase(slug.value());
        if (existing.isPresent()) {
            Tenant tenant = existing.get();
            if (tenant.getProvisioningState() == ProvisioningState.TENANT_CREATED) {
                // A retry of an interrupted attempt: resume rather than duplicate.
                return tenant;
            }
            // A different gym already holds the code. Say nothing about it
            // (spec FR-002b) — not its name, not its state, not that it is active.
            throw ApiException.conflict(ErrorTypes.SLUG_TAKEN, "Short code unavailable",
                    "That short code is already in use.");
        }
        Tenant tenant = Tenant.provision(slug, name, email, phone);
        try {
            tenants.saveAndFlush(tenant);
        } catch (DataIntegrityViolationException e) {
            // Lost a race against a concurrent provisioning of the same code.
            // The unique index is what guarantees exactly one tenant results.
            throw ApiException.conflict(ErrorTypes.SLUG_TAKEN, "Short code unavailable",
                    "That short code is already in use.");
        }
        configurations.save(
                Configuration.create(tenant.getId(), currency, timezone, enrollmentFee));
        return tenant;
    }

    /** Marks the subscription attached. Idempotent, so a retry is harmless. */
    @Transactional
    public Tenant markSubscribed(UUID tenantId) {
        Tenant tenant = require(tenantId);
        tenant.markSubscribed();
        return tenant;
    }

    /**
     * Records the tenant's owner, after confirming with People that the person
     * exists, is active and is staff of this tenant (spec FR-004).
     *
     * <p>People is feature 003, so until it exists this refuses with 503. That is
     * the specified behaviour: an owner recorded without confirmation could be a
     * person who does not exist.
     */
    @Transactional
    public Tenant assignOwner(UUID tenantId, UUID staffId) {
        Tenant tenant = require(tenantId);
        StaffSummary staff = peopleClient.confirmActiveStaff(staffId)
                .orElseThrow(() -> ApiException.ruleViolated(
                        "That person is not active staff of this gym."));
        if (!staff.active()) {
            throw ApiException.ruleViolated("That person is not active staff of this gym.");
        }
        tenant.assignOwner(staff.userId());
        return tenant;
    }

    /** Finishes provisioning. Refuses until an owner exists, so unreachable before 003. */
    @Transactional
    public Tenant complete(UUID tenantId) {
        Tenant tenant = require(tenantId);
        boolean wasIncomplete = tenant.getProvisioningState() != ProvisioningState.COMPLETE;
        tenant.completeProvisioning();
        if (wasIncomplete) {
            // No staff actor exists for an operator action, so the event is
            // attributed to the system (spec FR-014b).
            outbox.append(DomainEvent.systemAction("organization.tenant.provisioned",
                    tenant.getId(), Map.of("tenantId", tenant.getId().toString(),
                            "name", tenant.getName())));
        }
        return tenant;
    }

    @Transactional(readOnly = true)
    public Tenant get(UUID tenantId) {
        return require(tenantId);
    }

    private Tenant require(UUID tenantId) {
        return tenants.findById(tenantId).orElseThrow(() -> ApiException.notFound("The gym"));
    }
}
