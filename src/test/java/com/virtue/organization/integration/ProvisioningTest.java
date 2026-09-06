package com.virtue.organization.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.virtue.organization.api.error.ApiException;
import com.virtue.organization.domain.configuration.ConfigurationRepository;
import com.virtue.organization.domain.tenant.ProvisioningState;
import com.virtue.organization.domain.tenant.Slug;
import com.virtue.organization.domain.tenant.Tenant;
import com.virtue.organization.domain.tenant.TenantProvisioningService;
import com.virtue.organization.domain.tenant.TenantRepository;
import com.virtue.organization.domain.tenant.TenantStatus;
import com.virtue.organization.security.TenantContext;
import com.virtue.organization.support.IntegrationTestBase;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ProvisioningTest extends IntegrationTestBase {

    @Autowired
    private TenantProvisioningService provisioning;

    @Autowired
    private TenantRepository tenants;

    @Autowired
    private ConfigurationRepository configurations;

    @AfterEach
    void clearScope() {
        TenantContext.clear();
    }

    @Autowired
    private org.springframework.transaction.support.TransactionTemplate transactions;

    /**
     * Reads inside a transaction with the scope set, as a request does.
     *
     * <p>A bare repository call outside one is not scoped: Hibernate's read-only
     * path leaves the connection in autocommit, where {@code SET LOCAL} cannot
     * apply. It returns nothing rather than everything, so the sharp edge is
     * safe, but tenant data has to be read inside a transaction to be seen.
     */
    private <T> T asTenant(java.util.UUID tenantId, java.util.function.Supplier<T> read) {
        TenantContext.set(tenantId);
        try {
            return transactions.execute(status -> read.get());
        } finally {
            TenantContext.clear();
        }
    }

    private Tenant provision(String slug) {
        return provisioning.provision(new Slug(slug), slug + " Gym", "owner@" + slug + ".com",
                "+57 300 000 0000", "COP", "America/Bogota", new BigDecimal("50000.00"));
    }

    @Test
    @DisplayName("creates the tenant and its configuration, unusable until complete")
    void createsTenantAndConfiguration() {
        Tenant tenant = provision("alpha-gym");

        assertThat(tenant.getProvisioningState()).isEqualTo(ProvisioningState.TENANT_CREATED);
        assertThat(tenant.getStatus()).isEqualTo(TenantStatus.PROVISIONING);
        assertThat(tenant.isUsable()).isFalse();
        assertThat(tenant.getOwnerUserId()).isNull();

        assertThat(asTenant(tenant.getId(), () -> configurations.findByTenantId(tenant.getId())))
                .as("configuration is created in the same transaction as the tenant")
                .isPresent()
                .hasValueSatisfying(configuration -> {
                    assertThat(configuration.getCurrency()).isEqualTo("COP");
                    assertThat(configuration.getTimezone()).isEqualTo("America/Bogota");
                    assertThat(configuration.getEnrollmentFee())
                            .isEqualByComparingTo(new BigDecimal("50000.00"));
                });
    }

    @Test
    @DisplayName("provisioning the same gym again resumes rather than duplicating")
    void provisioningIsIdempotentWhileIncomplete() {
        Tenant first = provision("beta-gym");
        Tenant second = provision("beta-gym");

        assertThat(second.getId()).isEqualTo(first.getId());
        assertThat(tenants.findBySlugIgnoringCase("beta-gym")).isPresent();
        assertThat(asTenant(first.getId(), () -> configurations.findByTenantId(first.getId())))
                .as("the resumed attempt did not create a second configuration")
                .isPresent();
    }

    @Test
    @DisplayName("the subscription step is idempotent")
    void subscriptionStepIsIdempotent() {
        Tenant tenant = provision("gamma-gym");

        provisioning.markSubscribed(tenant.getId());
        provisioning.markSubscribed(tenant.getId());

        assertThat(provisioning.get(tenant.getId()).getProvisioningState())
                .isEqualTo(ProvisioningState.SUBSCRIBED);
    }

    @Test
    @DisplayName("completion is refused while the gym has no owner")
    void completionRequiresAnOwner() {
        Tenant tenant = provision("delta-gym");
        provisioning.markSubscribed(tenant.getId());

        assertThatThrownBy(() -> provisioning.complete(tenant.getId()))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("owner");

        Tenant unchanged = provisioning.get(tenant.getId());
        assertThat(unchanged.isUsable()).isFalse();
        assertThat(unchanged.getProvisioningState()).isNotEqualTo(ProvisioningState.COMPLETE);
    }

    @Test
    @DisplayName("assigning an owner is refused while People cannot confirm the person")
    void ownerAssignmentFailsClosedWithoutPeople() {
        Tenant tenant = provision("epsilon-gym");

        assertThatThrownBy(() -> provisioning.assignOwner(tenant.getId(), UUID.randomUUID()))
                .as("People is feature 003; until then nobody can be recorded as owner")
                .isInstanceOf(ApiException.class);

        assertThat(provisioning.get(tenant.getId()).getOwnerUserId())
                .as("no owner is recorded unvalidated")
                .isNull();
    }

    @Test
    @DisplayName("an unknown gym is not found")
    void unknownTenantIsNotFound() {
        assertThatThrownBy(() -> provisioning.get(UUID.randomUUID()))
                .isInstanceOf(ApiException.class);
    }

    @Test
    @DisplayName("concurrent provisioning of one short code yields exactly one gym")
    void concurrentProvisioningYieldsOneTenant() throws Exception {
        int attempts = 8;
        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        try {
            List<Callable<UUID>> tasks = java.util.Collections.nCopies(attempts,
                    () -> {
                        try {
                            return provision("zeta-gym").getId();
                        } catch (RuntimeException e) {
                            return null;
                        }
                    });
            List<Future<UUID>> results = pool.invokeAll(tasks);

            List<UUID> created = results.stream()
                    .map(future -> {
                        try {
                            return future.get();
                        } catch (Exception e) {
                            return null;
                        }
                    })
                    .filter(java.util.Objects::nonNull)
                    .distinct()
                    .toList();

            assertThat(created)
                    .as("the unique index, not application logic, is what settles the race")
                    .hasSize(1);
        } finally {
            pool.shutdownNow();
        }
    }
}
