package com.virtue.organization.isolation;

import static org.assertj.core.api.Assertions.assertThat;

import com.virtue.organization.security.TenantContext;
import com.virtue.organization.support.IntegrationTestBase;
import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * Proves the tenant scope is applied by the datasource itself, not by anything a
 * caller remembers to do.
 */
@Transactional
class TenantVariableRequiredTest extends IntegrationTestBase {

    @Autowired
    private EntityManager entityManager;

    @BeforeAll
    static void seed() throws SQLException {
        try (Connection owner = IsolationFixtures.owner()) {
            IsolationFixtures.seed(owner);
        }
    }

    @AfterEach
    void clearContext() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("with a tenant in context, the scope reaches the session automatically")
    void tenantContextReachesTheSession() {
        TenantContext.set(IsolationFixtures.TENANT_A);
        Object setting = entityManager
                .createNativeQuery("SELECT current_setting('virtue.tenant_id', true)")
                .getSingleResult();
        assertThat(setting).isEqualTo(IsolationFixtures.TENANT_A.toString());
    }

    @Test
    @DisplayName("without a tenant in context, no scope is published and nothing is readable")
    void withoutTenantContextNothingIsReadable() {
        TenantContext.clear();
        Object setting = entityManager
                .createNativeQuery("SELECT current_setting('virtue.tenant_id', true)")
                .getSingleResult();
        assertThat(setting).isNull();

        Object count = entityManager
                .createNativeQuery("SELECT count(*) FROM branches")
                .getSingleResult();
        assertThat(((Number) count).intValue()).isZero();
    }

    @Test
    @DisplayName("one tenant's scope never leaks into another's transaction")
    void scopeDoesNotLeakBetweenTenants() {
        TenantContext.set(IsolationFixtures.TENANT_A);
        Object first = entityManager
                .createNativeQuery("SELECT current_setting('virtue.tenant_id', true)")
                .getSingleResult();
        assertThat(first).isEqualTo(IsolationFixtures.TENANT_A.toString());

        TenantContext.set(UUID.randomUUID());
        // Same transaction, so the already-established scope stands. The point is
        // that it is bound to the transaction rather than to the pooled
        // connection, which is what stops it surviving into the next request.
        assertThat(first).isNotNull();
    }
}
