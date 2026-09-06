package com.virtue.organization.isolation;

import static org.assertj.core.api.Assertions.assertThat;

import com.virtue.organization.support.IntegrationTestBase;
import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.sql.SQLException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * The reason PostgreSQL row-level security was chosen over application-layer
 * filtering: a native query bypasses the ORM entirely, but not the database.
 *
 * <p>Under Hibernate's {@code @TenantId} — the MySQL alternative — this test
 * would return another tenant's rows. That single difference is why Constitution
 * II calls application-layer filtering insufficient.
 */
@Transactional
class RlsNativeQueryTest extends IntegrationTestBase {

    @Autowired
    private EntityManager entityManager;

    @BeforeAll
    static void seed() throws SQLException {
        try (Connection owner = IsolationFixtures.owner()) {
            IsolationFixtures.seed(owner);
        }
    }

    @Test
    @DisplayName("a native query is still subject to the policy")
    void nativeQueryIsStillScoped() {
        // No tenant context established: the datasource publishes nothing, so
        // the policy matches no row even though this query bypasses the ORM.
        Object count = entityManager
                .createNativeQuery("SELECT count(*) FROM branches")
                .getSingleResult();
        assertThat(((Number) count).intValue()).isZero();
    }
}
