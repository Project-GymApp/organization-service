package com.virtue.organization.domain.tenant;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TenantRepository extends JpaRepository<Tenant, UUID> {

    /** Matches the {@code lower(slug)} unique index; Auth calls this at sign-in. */
    @Query("SELECT t FROM Tenant t WHERE lower(t.slug) = lower(:slug)")
    Optional<Tenant> findBySlugIgnoringCase(@Param("slug") String slug);

    @Query("SELECT count(t) > 0 FROM Tenant t WHERE lower(t.slug) = lower(:slug)")
    boolean existsBySlugIgnoringCase(@Param("slug") String slug);

    /** Held while a suspension opens or closes, so its state always matches the open causes. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Tenant t WHERE t.id = :id")
    Optional<Tenant> findLocked(@Param("id") UUID id);

    /**
     * Name or short code containing the text, without case or accents: decomposed
     * first, so lower-casing meets plain letters whatever the database's locale.
     * {@code strpos} and not {@code LIKE}: % and _ are ordinary characters.
     *
     * @param ids gyms as a PostgreSQL array literal, or null for any
     */
    @Query(nativeQuery = true, value = """
            SELECT t.* FROM tenants t
            WHERE (CAST(:text AS text) IS NULL OR strpos(
                    lower(regexp_replace(normalize(t.name || chr(10) || t.slug, NFD), '[\u0300-\u036f]', '', 'g')),
                    lower(regexp_replace(normalize(CAST(:text AS text), NFD), '[\u0300-\u036f]', '', 'g'))) > 0)
              AND (CAST(:status AS text) IS NULL OR t.status = :status)
              AND (CAST(:ids AS text) IS NULL OR t.id = ANY (CAST(CAST(:ids AS text) AS uuid[])))
              AND (CAST(:after AS uuid) IS NULL OR (t.created_at, t.id) <
                    (SELECT c.created_at, c.id FROM tenants c WHERE c.id = CAST(:after AS uuid)))
            ORDER BY t.created_at DESC, t.id DESC
            LIMIT :limit""")
    List<Tenant> search(@Param("text") String text, @Param("status") String status, @Param("ids") String ids,
            @Param("after") UUID after, @Param("limit") int limit);
}
