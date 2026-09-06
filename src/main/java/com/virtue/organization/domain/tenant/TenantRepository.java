package com.virtue.organization.domain.tenant;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TenantRepository extends JpaRepository<Tenant, UUID> {

    /**
     * Case-insensitive lookup, matching the {@code lower(slug)} unique index.
     * Backs contract C7a, which Auth calls at sign-in.
     */
    @Query("SELECT t FROM Tenant t WHERE lower(t.slug) = lower(:slug)")
    Optional<Tenant> findBySlugIgnoringCase(@Param("slug") String slug);

    @Query("SELECT count(t) > 0 FROM Tenant t WHERE lower(t.slug) = lower(:slug)")
    boolean existsBySlugIgnoringCase(@Param("slug") String slug);
}
