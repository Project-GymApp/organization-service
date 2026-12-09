package com.virtue.organization.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.virtue.organization.domain.DomainException;
import com.virtue.organization.domain.configuration.Configuration;
import com.virtue.organization.domain.configuration.ConfigurationService;
import com.virtue.organization.domain.tenant.Slug;
import com.virtue.organization.domain.tenant.Tenant;
import com.virtue.organization.domain.tenant.TenantIdentityService;
import com.virtue.organization.domain.tenant.TenantProvisioningService;
import com.virtue.organization.security.TenantContext;
import com.virtue.organization.support.IntegrationTestBase;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

class ConfigurationTest extends IntegrationTestBase {

    @Autowired
    private ConfigurationService configuration;

    @Autowired
    private TenantIdentityService identity;

    @Autowired
    private TenantProvisioningService provisioning;

    @Autowired
    private TransactionTemplate transactions;

    @AfterEach
    void clearScope() {
        TenantContext.clear();
    }

    private UUID aGym() {
        String slug = "config-" + UUID.randomUUID().toString().substring(0, 8);
        return provisioning.provision(new Slug(slug), "Gym", null, null,
                "COP", "America/Bogota", new BigDecimal("50000")).getId();
    }

    private <T> T as(UUID tenantId, Supplier<T> work) {
        TenantContext.set(tenantId);
        try {
            return transactions.execute(status -> work.get());
        } finally {
            TenantContext.clear();
        }
    }

    @Test
    @DisplayName("a provisioned gym has exactly one configuration")
    void oneConfigurationPerGym() {
        UUID tenant = aGym();

        Configuration found = as(tenant, configuration::current);

        assertThat(found.getTenantId()).isEqualTo(tenant);
        assertThat(found.getCurrency()).isEqualTo("COP");
        assertThat(found.getEnrollmentFee()).isEqualByComparingTo(new BigDecimal("50000"));
    }

    @Test
    @DisplayName("changed values are served from that moment on")
    void changesAreServedImmediately() {
        UUID tenant = aGym();

        as(tenant, () -> configuration.update("USD", "America/New_York",
                new BigDecimal("75000"), null, null));

        Configuration after = as(tenant, configuration::current);
        assertThat(after.getCurrency()).isEqualTo("USD");
        assertThat(after.getTimezone()).isEqualTo("America/New_York");
        assertThat(after.getEnrollmentFee()).isEqualByComparingTo(new BigDecimal("75000"));
    }

    @Test
    @DisplayName("an unrecognised currency or timezone is refused")
    void invalidValuesAreRefused() {
        UUID tenant = aGym();

        assertThatThrownBy(() -> as(tenant,
                () -> configuration.update("NOPE", null, null, null, null)))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("currency");

        assertThatThrownBy(() -> as(tenant,
                () -> configuration.update(null, "Mars/Olympus", null, null, null)))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("timezone");

        Configuration unchanged = as(tenant, configuration::current);
        assertThat(unchanged.getCurrency()).isEqualTo("COP");
        assertThat(unchanged.getTimezone()).isEqualTo("America/Bogota");
    }

    @Test
    @DisplayName("a negative enrollment fee is refused")
    void negativeFeeIsRefused() {
        UUID tenant = aGym();

        assertThatThrownBy(() -> as(tenant,
                () -> configuration.update(null, null, new BigDecimal("-1"), null, null)))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("a gym can edit its own identity but not its short code or status")
    void identityIsEditableButShortCodeIsNot() {
        UUID tenant = aGym();
        Tenant before = as(tenant, identity::current);

        Tenant after = as(tenant, () -> identity.update("Renamed Gym", "logos/new.png",
                "hello@gym.com", "+57 2"));

        assertThat(after.getName()).isEqualTo("Renamed Gym");
        assertThat(after.getLogoKey()).isEqualTo("logos/new.png");
        assertThat(after.getSlug())
                .as("there is no operation that renames a short code")
                .isEqualTo(before.getSlug());
        assertThat(after.getStatus())
                .as("a gym cannot change its own status")
                .isEqualTo(before.getStatus());
    }

    @Test
    @DisplayName("another gym's configuration is not reachable")
    void configurationIsScopedToTheGym() {
        UUID first = aGym();
        UUID second = aGym();

        as(first, () -> configuration.update("USD", null, null, null, null));

        assertThat(as(second, configuration::current).getCurrency())
                .as("the other gym's change is invisible here")
                .isEqualTo("COP");
    }
}
