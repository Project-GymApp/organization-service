package com.virtue.organization.domain.tenant;

import com.virtue.organization.domain.DomainException;
import com.virtue.organization.domain.configuration.ConfigurationRepository;
import com.virtue.organization.persistence.TenantScope;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TenantDirectory {

    public record Found(Tenant tenant, List<SuspensionCause> openCauses) {
    }

    private final TenantRepository tenants;
    private final TenantSuspensionRepository suspensions;
    private final ConfigurationRepository configurations;
    private final TenantScope tenantScope;

    public TenantDirectory(TenantRepository tenants, TenantSuspensionRepository suspensions,
            ConfigurationRepository configurations, TenantScope tenantScope) {
        this.tenants = tenants;
        this.suspensions = suspensions;
        this.configurations = configurations;
        this.tenantScope = tenantScope;
    }

    @Transactional(readOnly = true)
    public List<Found> search(String text, TenantStatus status, List<UUID> only, UUID after, int limit) {
        if (only != null && only.isEmpty()) {
            return List.of();
        }
        List<Tenant> found = tenants.search(text, status == null ? null : status.name(),
                only == null ? null : only.stream().map(UUID::toString).collect(Collectors.joining(",", "{", "}")),
                after, limit + 1);
        Map<UUID, List<SuspensionCause>> causes = suspensions
                .findOpen(found.stream().map(Tenant::getId).toList()).stream()
                .collect(Collectors.groupingBy(TenantSuspension::getTenantId,
                        Collectors.mapping(TenantSuspension::getCause, Collectors.toList())));
        return found.stream().map(t -> new Found(t, causes.getOrDefault(t.getId(), List.of()))).toList();
    }

    @Transactional(readOnly = true)
    public TenantDetail detail(UUID tenantId) {
        Tenant tenant = tenants.findById(tenantId).orElseThrow(() -> DomainException.notFound("The gym"));
        tenantScope.adopt(tenantId);
        return new TenantDetail(tenant, configurations.findByTenantId(tenantId),
                suspensions.findByTenantIdOrderByOpenedAtDesc(tenantId));
    }
}
