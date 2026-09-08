package com.virtue.organization.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.virtue.organization.api.error.ApiException;
import com.virtue.organization.domain.branch.Branch;
import com.virtue.organization.domain.branch.BranchService;
import com.virtue.organization.domain.tenant.Slug;
import com.virtue.organization.domain.tenant.TenantProvisioningService;
import com.virtue.organization.security.TenantContext;
import com.virtue.organization.support.IntegrationTestBase;
import com.virtue.organization.support.TestTokens;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * What the service still does when its one dependency is absent, and what the
 * operator surface refuses.
 *
 * <p>People does not exist yet, so this runs in exactly the degraded state the
 * architecture predicts rather than a simulated one.
 */
class DegradedOperationTest extends IntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BranchService branches;

    @Autowired
    private TenantProvisioningService provisioning;

    @Autowired
    private TransactionTemplate transactions;

    private final HttpClient http = HttpClient.newHttpClient();

    @AfterEach
    void clearScope() {
        TenantContext.clear();
    }

    private UUID aGym() {
        String slug = "degraded-" + UUID.randomUUID().toString().substring(0, 8);
        return provisioning.provision(new Slug(slug), "Gym", null, null,
                "COP", "America/Bogota", BigDecimal.ZERO).getId();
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
    @DisplayName("everything except assignment works with People unreachable")
    void onlyAssignmentDegrades() throws Exception {
        UUID tenant = aGym();
        Branch branch = as(tenant, () -> branches.open("Sede Norte", null, null, null, null, null));
        String token = TestTokens.forStaff(tenant, UUID.randomUUID(),
                "branches.read", "branches.update", "configuration.read");

        mockMvc.perform(get("/api/v1/branches/" + branch.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/configuration").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/branches/" + branch.getId() + "/deactivate")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        assertThatThrownBy(() -> as(tenant,
                () -> branches.assignManager(branch.getId(), UUID.randomUUID())))
                .as("only the operation that genuinely needs People is refused")
                .isInstanceOf(ApiException.class);
    }

    @Test
    @DisplayName("the operator port refuses a staff token and serves no tenant path")
    void operatorPortIsSeparate() throws Exception {
        String token = TestTokens.forStaff(UUID.randomUUID(), UUID.randomUUID(), "tenant.update");

        HttpResponse<String> withStaffToken = http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + OPERATOR_PORT
                                + "/operator/v1/tenants"))
                        .header("Content-Type", "application/json")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Operator-Credential", OPERATOR_CREDENTIAL)
                        .POST(HttpRequest.BodyPublishers.ofString("{}")).build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(withStaffToken.statusCode()).isEqualTo(401);

        HttpResponse<String> tenantPathOnOperatorPort = http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + OPERATOR_PORT
                                + "/api/v1/branches"))
                        .header("X-Operator-Credential", OPERATOR_CREDENTIAL)
                        .GET().build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(tenantPathOnOperatorPort.statusCode())
                .as("the operator credential grants nothing on the tenant-facing API")
                .isNotEqualTo(200);
    }

    @Test
    @DisplayName("health and readiness answer while the only dependency is absent")
    void healthReportsUpWithoutPeople() throws Exception {
        HttpResponse<String> health = http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + MANAGEMENT_PORT
                        + "/actuator/health/readiness")).GET().build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(health.statusCode())
                .as("People being absent must not make this service report itself unready")
                .isEqualTo(200);
        assertThat(health.body()).contains("UP");
    }

    @Test
    @DisplayName("the operator paths are unreachable on the application port")
    void operatorPathsAreDeniedOnTheApplicationPort() throws Exception {
        String token = TestTokens.forStaff(UUID.randomUUID(), UUID.randomUUID(), "tenant.update");

        mockMvc.perform(get("/operator/v1/tenants/" + UUID.randomUUID())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }
}
