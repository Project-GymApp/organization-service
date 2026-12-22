package com.virtue.organization.domain.page;

import com.virtue.organization.domain.DomainException;
import com.virtue.organization.domain.branch.BranchRepository;
import com.virtue.organization.domain.branch.BranchStatus;
import com.virtue.organization.domain.configuration.ConfigurationRepository;
import com.virtue.organization.domain.tenant.Tenant;
import com.virtue.organization.domain.tenant.TenantRepository;
import com.virtue.organization.events.DomainEvent;
import com.virtue.organization.events.OutboxWriter;
import com.virtue.organization.persistence.TenantScope;
import com.virtue.organization.security.TenantContext;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GymPageService {

    private final GymPageRepository pages;
    private final TenantRepository tenants;
    private final ConfigurationRepository configurations;
    private final BranchRepository branches;
    private final TenantScope scope;
    private final OutboxWriter outbox;

    public GymPageService(GymPageRepository pages, TenantRepository tenants,
            ConfigurationRepository configurations, BranchRepository branches, TenantScope scope,
            OutboxWriter outbox) {
        this.pages = pages;
        this.tenants = tenants;
        this.configurations = configurations;
        this.branches = branches;
        this.scope = scope;
        this.outbox = outbox;
    }

    @Transactional(readOnly = true)
    public GymOnPage shown(String slug) {
        Tenant tenant = tenants.findBySlugIgnoringCase(slug).orElseThrow(DomainException::pageNotFound);
        scope.adopt(tenant.getId());
        return gym(tenant, pages.findShown(tenant.getId()).orElseThrow(DomainException::pageNotFound));
    }

    @Transactional(readOnly = true)
    public GymOnPage current() {
        Tenant tenant = required(tenants.findById(TenantContext.require()));
        return gym(tenant, pageOf(tenant.getId()));
    }

    @Transactional(readOnly = true)
    public Optional<String> whatsapp() {
        return pages.findById(TenantContext.require()).map(GymPage::getWhatsapp);
    }

    @Transactional
    public GymOnPage change(boolean published, String description, String whatsapp) {
        Tenant tenant = required(tenants.findLocked(TenantContext.require()));
        GymPage page = pageOf(tenant.getId());
        boolean switched = page.isPublished() != published;
        page.change(published, description, whatsapp);
        pages.save(page);
        if (switched) {
            outbox.append(DomainEvent.performed("organization.page.changed", tenant.getId(),
                    Map.of("tenantId", tenant.getId().toString(), "published", published)));
        }
        return gym(tenant, page);
    }

    private GymPage pageOf(UUID tenantId) {
        return pages.findById(tenantId).orElseGet(() -> GymPage.untouched(tenantId));
    }

    private GymOnPage gym(Tenant tenant, GymPage page) {
        return new GymOnPage(tenant, page,
                configurations.findByTenantId(tenant.getId())
                        .orElseThrow(() -> DomainException.notFound("The configuration")),
                branches.findByStatusOrderByNameAscIdAsc(BranchStatus.ACTIVE));
    }

    private static Tenant required(Optional<Tenant> tenant) {
        return tenant.orElseThrow(() -> DomainException.notFound("The gym"));
    }
}
