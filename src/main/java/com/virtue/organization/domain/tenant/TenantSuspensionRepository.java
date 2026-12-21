package com.virtue.organization.domain.tenant;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TenantSuspensionRepository extends JpaRepository<TenantSuspension, UUID> {

    @Query("SELECT s FROM TenantSuspension s WHERE s.tenantId = :tenantId AND s.cause = :cause AND s.closedAt IS NULL")
    Optional<TenantSuspension> findOpen(@Param("tenantId") UUID tenantId, @Param("cause") SuspensionCause cause);

    @Query("SELECT count(s) FROM TenantSuspension s WHERE s.tenantId = :tenantId AND s.closedAt IS NULL")
    long countOpen(@Param("tenantId") UUID tenantId);

    @Query("SELECT s FROM TenantSuspension s WHERE s.tenantId IN :tenantIds AND s.closedAt IS NULL ORDER BY s.openedAt")
    List<TenantSuspension> findOpen(@Param("tenantIds") Collection<UUID> tenantIds);

    List<TenantSuspension> findByTenantIdOrderByOpenedAtDesc(UUID tenantId);
}
