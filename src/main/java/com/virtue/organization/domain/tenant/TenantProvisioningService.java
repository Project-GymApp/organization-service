package com.virtue.organization.domain.tenant;

import com.virtue.organization.api.error.ApiException;
import com.virtue.organization.api.error.ErrorTypes;
import com.virtue.organization.client.people.PeopleClient;
import com.virtue.organization.client.people.StaffSummary;
import com.virtue.organization.domain.configuration.Configuration;
import com.virtue.organization.domain.configuration.ConfigurationRepository;
import com.virtue.organization.events.DomainEvent;
import com.virtue.organization.events.OutboxWriter;
import com.virtue.organization.persistence.TenantScope;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Provisions gyms as a sequence of idempotent steps rather than one transaction.
 *
 * <p>A tenant needs an owner and the owner is a person inside that tenant, which
 * across a service boundary cannot be atomic. There is no rollback: an
 * interrupted provisioning leaves an unusable tenant and a retry resumes.
 */
@Service
public class TenantProvisioningService {

    private final TenantRepository tenants;
    private final ConfigurationRepository configurations;
    private final PeopleClient peopleClient;
    private final OutboxWriter outbox;
    private final TenantScope tenantScope;

    public TenantProvisioningService(TenantRepository tenants,
            ConfigurationRepository configurations, PeopleClient peopleClient, OutboxWriter outbox,
            TenantScope tenantScope) {
        this.tenants = tenants;
        this.configurations = configurations;
        this.peopleClient = peopleClient;
        this.outbox = outbox;
        this.tenantScope = tenantScope;
    }

    @Transactional
    public Tenant provision(Slug slug, String name, String email, String phone,
            String currency, String timezone, BigDecimal enrollmentFee) {
        Optional<Tenant> existing = tenants.findBySlugIgnoringCase(slug.value());
        if (existing.isPresent()) {
            return resumeOrRefuse(existing.get());
        }
        Tenant tenant = Tenant.provision(slug, name, email, phone);
        try {
            tenants.saveAndFlush(tenant);
        } catch (DataIntegrityViolationException e) {
            throw slugTaken();
        }
        tenantScope.adopt(tenant.getId());
        configurations.save(
                Configuration.create(tenant.getId(), currency, timezone, enrollmentFee));
        return tenant;
    }

    @Transactional
    public Tenant markSubscribed(UUID tenantId) {
        Tenant tenant = require(tenantId);
        tenant.markSubscribed();
        return tenant;
    }

    @Transactional
    public Tenant assignOwner(UUID tenantId, UUID staffId) {
        Tenant tenant = require(tenantId);
        StaffSummary staff = peopleClient.confirmActiveStaff(tenantId, staffId)
                .filter(StaffSummary::active)
                .orElseThrow(() -> ApiException.ruleViolated(
                        "That person is not active staff of this gym."));
        tenant.assignOwner(staff.userId());
        return tenant;
    }

    @Transactional
    public Tenant complete(UUID tenantId) {
        Tenant tenant = require(tenantId);
        boolean alreadyComplete = tenant.getProvisioningState() == ProvisioningState.COMPLETE;
        tenant.completeProvisioning();
        if (!alreadyComplete) {
            outbox.append(DomainEvent.systemAction("organization.tenant.provisioned",
                    tenant.getId(), Map.of("tenantId", tenant.getId().toString(),
                            "name", tenant.getName())));
        }
        return tenant;
    }

    @Transactional
    public Tenant suspend(UUID tenantId) {
        Tenant tenant = require(tenantId);
        tenant.suspend();
        outbox.append(DomainEvent.systemAction("organization.tenant.suspended",
                tenant.getId(), Map.of("tenantId", tenant.getId().toString())));
        return tenant;
    }

    @Transactional
    public Tenant reactivate(UUID tenantId) {
        Tenant tenant = require(tenantId);
        tenant.reactivate();
        outbox.append(DomainEvent.systemAction("organization.tenant.reactivated",
                tenant.getId(), Map.of("tenantId", tenant.getId().toString())));
        return tenant;
    }

    @Transactional(readOnly = true)
    public Tenant get(UUID tenantId) {
        return require(tenantId);
    }

    private Tenant resumeOrRefuse(Tenant existing) {
        if (existing.getProvisioningState() == ProvisioningState.TENANT_CREATED) {
            return existing;
        }
        throw slugTaken();
    }

    /** Says nothing about the gym holding the code: not its name, state or existence. */
    private ApiException slugTaken() {
        return ApiException.conflict(ErrorTypes.SLUG_TAKEN, "Short code unavailable",
                "That short code is already in use.");
    }

    private Tenant require(UUID tenantId) {
        return tenants.findById(tenantId).orElseThrow(() -> ApiException.notFound("The gym"));
    }
}
