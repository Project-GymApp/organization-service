package com.virtue.organization.isolation;

import static org.assertj.core.api.Assertions.assertThat;

import com.virtue.organization.security.TenantContext;
import com.virtue.organization.support.IntegrationTestBase;
import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Proves the tenant scope reaches the database session because the datasource
 * puts it there, not because any caller remembered to.
 *
 * <h2>Ordering matters, and this test mirrors production</h2>
 * The scope is applied when a connection is acquired, so the tenant must be
 * established <em>before</em> the transaction begins. In production that is
 * guaranteed by the filter chain: the tenant is read from the verified token
 * before the request reaches a controller, and the transaction starts inside the
 * service method.
 *
 * <p>These tests therefore set the context and then open a transaction, rather
 * than using {@code @Transactional} on the class — which would begin the
 * transaction before the test body could establish anything, and test an ordering
 * that never occurs at runtime.
 *
 * <p>When the ordering is violated anyway, the scope is simply absent and reads
 * return nothing. That is the fail-closed direction: the mistake yields no data
 * rather than everyone's.
 */
class TenantVariableRequiredTest extends IntegrationTestBase {

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private TransactionTemplate transactionTemplate;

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
                // No WHERE clause anywhere: the policy is what limits this.
                .createNativeQuery("SELECT count(*) FROM branches")
                .getSingleResult());

        assertThat(count.intValue()).isOne();
    }

    @Test
    @DisplayName("without a tenant in context, nothing is published and nothing is readable")
    void withoutTenantContextNothingIsReadable() {
        TenantContext.clear();

        // Either unset or reverted to blank by a previous transaction on this
        // pooled connection. Both mean "no tenant", and V6 makes the policy
        // treat them identically.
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

        // A different tenant on the same pooled connection. SET LOCAL bound the
        // previous value to its own transaction, so nothing carries over.
        TenantContext.set(IsolationFixtures.TENANT_B);
        Object second = transactionTemplate.execute(status -> entityManager
                .createNativeQuery("SELECT current_setting('virtue.tenant_id', true)")
                .getSingleResult());
        assertThat(second).isEqualTo(IsolationFixtures.TENANT_B.toString());
    }
}
