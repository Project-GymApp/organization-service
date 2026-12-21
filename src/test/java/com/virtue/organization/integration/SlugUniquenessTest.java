package com.virtue.organization.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.virtue.organization.domain.DomainException;
import com.virtue.organization.domain.tenant.ProvisioningState;
import com.virtue.organization.domain.tenant.Slug;
import com.virtue.organization.domain.tenant.Tenant;
import com.virtue.organization.domain.tenant.TenantProvisioningService;
import com.virtue.organization.support.IntegrationTestBase;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class SlugUniquenessTest extends IntegrationTestBase {

    /** Fresh each run: the test database may be kept between runs. */
    private final String run = UUID.randomUUID().toString().substring(0, 8);

    @Autowired
    private TenantProvisioningService provisioning;

    private Tenant provision(String slug) {
        return provisioning.provision(new Slug(slug), "Gym", null, null,
                "COP", "America/Bogota", BigDecimal.ZERO);
    }

    @Test
    @DisplayName("a code held by a completed gym is refused")
    void takenCodeIsRefused() {
        Tenant first = provision("taken-code-" + run);
        advance(first.getId());

        assertThatThrownBy(() -> provision("taken-code-" + run))
                .isInstanceOf(DomainException.class)
                .as("the message names no gym, no state and no owner")
                .hasMessageNotContainingAny("Gym", first.getId().toString())
                .hasMessageContaining("already in use");
    }

    @Test
    @DisplayName("codes differing only in case are the same code")
    void comparisonIgnoresCase() {
        Tenant first = provision("CaseCode-" + run);
        advance(first.getId());

        assertThatThrownBy(() -> provision("casecode-" + run))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> provision("CASECODE-" + run.toUpperCase()))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("a code is found however it is typed")
    void lookupIgnoresCase() {
        Tenant tenant = provision("MixedCase-" + run);

        assertThat(provisioning.get(tenant.getId()).getSlug())
                .as("stored as given")
                .isEqualTo("MixedCase-" + run);
        assertThat(tenant.getProvisioningState()).isEqualTo(ProvisioningState.TENANT_CREATED);
    }

    @Test
    @DisplayName("a malformed code is rejected before it reaches the database")
    void malformedCodeIsRejected() {
        assertThatThrownBy(() -> new Slug("no"))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new Slug("-leading-hyphen"))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new Slug("has spaces"))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new Slug(null))
                .isInstanceOf(DomainException.class);
    }
}
