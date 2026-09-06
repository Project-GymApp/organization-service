package com.virtue.organization.domain.configuration;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConfigurationRepository extends JpaRepository<Configuration, UUID> {

    Optional<Configuration> findByTenantId(UUID tenantId);
}
