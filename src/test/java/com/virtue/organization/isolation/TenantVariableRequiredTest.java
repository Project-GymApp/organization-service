package com.virtue.organization.isolation;

import static org.assertj.core.api.Assertions.assertThat;

import com.virtue.organization.security.TenantContext;
import com.virtue.organization.support.IntegrationTestBase;
import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

class TenantVariableRequiredTest extends IntegrationTestBase {

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void seed() throws SQLException {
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

        Object setting = transactionTemplate.execute(status -> entityManager
                .createNativeQuery("SELECT current_setting('virtue.tenant_id', true)")
                .getSingleResult());

        assertThat(setting).isEqualTo(IsolationFixtures.TENANT_A.toString());
    }

    @Test
    @DisplayName("a tenant sees only its own rows, without any query saying so")
    void readsAreScopedWithoutBeingFiltered() {
        TenantContext.set(IsolationFixtures.TENANT_A);

        Number count = transactionTemplate.execute(status -> (Number) entityManager
                .createNativeQuery("SELECT count(*) FROM branches")
                .getSingleResult());

        assertThat(count.intValue()).isOne();
    }

    @Test
    @DisplayName("without a tenant in context, nothing is published and nothing is readable")
    void withoutTenantContextNothingIsReadable() {
        TenantContext.clear();

        Object setting = transactionTemplate.execute(status -> entityManager
                .createNativeQuery("SELECT current_setting('virtue.tenant_id', true)")
                .getSingleResult());
        assertThat(setting).satisfiesAnyOf(
                value -> assertThat(value).isNull(),
                value -> assertThat(value).isEqualTo(""));

        Number count = transactionTemplate.execute(status -> (Number) entityManager
                .createNativeQuery("SELECT count(*) FROM branches")
                .getSingleResult());
        assertThat(count.intValue()).isZero();
    }

    @Test
    @DisplayName("one tenant's scope does not survive into another's transaction")
    void scopeDoesNotLeakBetweenTransactions() {
        TenantContext.set(IsolationFixtures.TENANT_A);
        Object first = transactionTemplate.execute(status -> entityManager
                .createNativeQuery("SELECT current_setting('virtue.tenant_id', true)")
                .getSingleResult());
        assertThat(first).isEqualTo(IsolationFixtures.TENANT_A.toString());

        TenantContext.set(IsolationFixtures.TENANT_B);
        Object second = transactionTemplate.execute(status -> entityManager
                .createNativeQuery("SELECT current_setting('virtue.tenant_id', true)")
                .getSingleResult());
        assertThat(second).isEqualTo(IsolationFixtures.TENANT_B.toString());
    }
}
