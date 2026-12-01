package com.virtue.organization.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.virtue.organization.domain.branch.Branch;
import com.virtue.organization.domain.branch.BranchService;
import com.virtue.organization.domain.tenant.Slug;
import com.virtue.organization.domain.tenant.Tenant;
import com.virtue.organization.domain.tenant.TenantProvisioningService;
import com.virtue.organization.security.TenantContext;
import com.virtue.organization.support.IntegrationTestBase;
import com.virtue.organization.support.TestTokens;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/** The contracts other services consume: C5 branch, C6 configuration, C7, C7a and C18 tenant. */
class InternalContractsTest extends IntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BranchService branches;

    @Autowired
    private TenantProvisioningService provisioning;

    @Autowired
    private TransactionTemplate transactions;

    @AfterEach
    void clearScope() {
        TenantContext.clear();
    }

    private Tenant aGym(String slug) {
        return provisioning.provision(new Slug(slug), "Gym", null, null,
                "COP", "America/Bogota", new BigDecimal("50000"));
    }

    private <T> T as(UUID tenantId, Supplier<T> work) {
        TenantContext.set(tenantId);
        try {
            return transactions.execute(status -> work.get());
        } finally {
            TenantContext.clear();
        }
    }

    private String tokenFor(UUID tenantId) {
        return TestTokens.forStaff(tenantId, UUID.randomUUID(), "branches.read");
    }

    @Test
    @DisplayName("C5 returns a branch summary and nothing more")
    void branchSummaryIsNarrow() throws Exception {
        Tenant gym = aGym("c5-" + UUID.randomUUID().toString().substring(0, 8));
        Branch branch = as(gym.getId(),
                () -> branches.open("Sede Norte", "Cra 7", "Bogota", "a@b.com", "+57", 100));

        mockMvc.perform(get("/internal/v1/branches/" + branch.getId())
                        .header("Authorization", "Bearer " + tokenFor(gym.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.branchId").value(branch.getId().toString()))
                .andExpect(jsonPath("$.name").value("Sede Norte"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.city").value("Bogota"))
                .andExpect(jsonPath("$.address").doesNotExist())
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$.capacity").doesNotExist());
    }

    @Test
    @DisplayName("C5 hides another gym's branch behind a not-found")
    void branchOfAnotherGymIsNotFound() throws Exception {
        Tenant owner = aGym("c5own-" + UUID.randomUUID().toString().substring(0, 8));
        Tenant other = aGym("c5oth-" + UUID.randomUUID().toString().substring(0, 8));
        Branch branch = as(owner.getId(),
                () -> branches.open("Private", null, null, null, null, null));

        mockMvc.perform(get("/internal/v1/branches/" + branch.getId())
                        .header("Authorization", "Bearer " + tokenFor(other.getId())))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("C6 returns operating values and omits branding and preferences")
    void configurationContractIsNarrow() throws Exception {
        Tenant gym = aGym("c6-" + UUID.randomUUID().toString().substring(0, 8));

        mockMvc.perform(get("/internal/v1/configuration")
                        .header("Authorization", "Bearer " + tokenFor(gym.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("COP"))
                .andExpect(jsonPath("$.timezone").value("America/Bogota"))
                .andExpect(jsonPath("$.enrollmentFee").value(50000))
                .andExpect(jsonPath("$.branding").doesNotExist())
                .andExpect(jsonPath("$.preferences").doesNotExist());
    }

    @Test
    @DisplayName("C7 reports whether a gym may be signed in to")
    void tenantStatusIsReported() throws Exception {
        Tenant gym = aGym("c7-" + UUID.randomUUID().toString().substring(0, 8));

        mockMvc.perform(get("/internal/v1/tenants/" + gym.getId() + "/status")
                        .header("Authorization", TestTokens.serviceBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provisioningState").value("TENANT_CREATED"))
                .andExpect(jsonPath("$.usable").value(false));
    }

    @Test
    @DisplayName("C7a resolves a short code however it is typed")
    void slugLookupIgnoresCase() throws Exception {
        String slug = "c7a-" + UUID.randomUUID().toString().substring(0, 8);
        Tenant gym = aGym(slug);

        mockMvc.perform(get("/internal/v1/tenants/by-slug/" + slug.toUpperCase())
                        .header("Authorization", TestTokens.serviceBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(gym.getId().toString()));
    }

    @Test
    @DisplayName("C7a gives an unknown code the same answer as one that never existed")
    void unknownSlugIsNotFound() throws Exception {
        mockMvc.perform(get("/internal/v1/tenants/by-slug/no-such-gym-anywhere")
                        .header("Authorization", TestTokens.serviceBearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("C18 names the gym and its short code, and nothing more")
    void identityIsNarrow() throws Exception {
        String slug = "c18-" + UUID.randomUUID().toString().substring(0, 8);
        Tenant gym = aGym(slug);

        mockMvc.perform(get("/internal/v1/tenants/" + gym.getId() + "/identity")
                        .header("Authorization", TestTokens.serviceBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(gym.getId().toString()))
                .andExpect(jsonPath("$.name").value("Gym"))
                .andExpect(jsonPath("$.slug").value(slug))
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$.phone").doesNotExist())
                .andExpect(jsonPath("$.logoKey").doesNotExist())
                .andExpect(jsonPath("$.status").doesNotExist());
    }

    @Test
    @DisplayName("C18 answers not-found for an unknown gym")
    void identityOfUnknownGymIsNotFound() throws Exception {
        mockMvc.perform(get("/internal/v1/tenants/" + UUID.randomUUID() + "/identity")
                        .header("Authorization", TestTokens.serviceBearer()))
                .andExpect(status().isNotFound());
    }
}
