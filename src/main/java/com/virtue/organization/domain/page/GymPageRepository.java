package com.virtue.organization.domain.page;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GymPageRepository extends JpaRepository<GymPage, UUID> {

    @Query("SELECT p FROM GymPage p JOIN Tenant t ON t.id = p.tenantId WHERE p.tenantId = :tenantId "
            + "AND p.published AND t.status = TenantStatus.ACTIVE "
            + "AND t.provisioningState = ProvisioningState.COMPLETE")
    Optional<GymPage> findShown(@Param("tenantId") UUID tenantId);
}
