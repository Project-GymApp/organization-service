package com.virtue.organization.domain.branch;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Every query is additionally constrained by the row-level security policy, so
 * none of these can reach another tenant even without a tenant predicate.
 */
public interface BranchRepository extends JpaRepository<Branch, UUID> {

    @Query("SELECT count(b) > 0 FROM Branch b WHERE lower(b.name) = lower(:name)")
    boolean existsByNameIgnoringCase(@Param("name") String name);

    @Query("SELECT count(b) > 0 FROM Branch b WHERE lower(b.name) = lower(:name) AND b.id <> :excluding")
    boolean existsByNameIgnoringCaseExcluding(@Param("name") String name,
            @Param("excluding") UUID excluding);

    @Query("SELECT b FROM Branch b WHERE (:status IS NULL OR b.status = :status) "
            + "AND (:after IS NULL OR b.id > :after) ORDER BY b.id")
    List<Branch> page(@Param("status") BranchStatus status, @Param("after") UUID after,
            Limit limit);

    Optional<Branch> findByIdAndStatus(UUID id, BranchStatus status);
}
