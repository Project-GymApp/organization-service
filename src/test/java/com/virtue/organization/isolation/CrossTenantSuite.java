package com.virtue.organization.isolation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import com.virtue.organization.support.IntegrationTestBase;
import com.virtue.organization.support.TestTokens;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

class CrossTenantSuite extends IntegrationTestBase {

    private static final UUID TENANT_A = UUID.fromString("cccccccc-3333-3333-3333-333333333333");
    private static final UUID TENANT_B = UUID.fromString("dddddddd-4444-4444-4444-444444444444");

    private static UUID branchOfB;

    @Autowired
    private MockMvc mockMvc;

    @BeforeEach
    void seed() throws SQLException {
        try (Connection owner = IsolationFixtures.owner()) {
            IsolationFixtures.tenant(owner, TENANT_A, "cross-a");
            IsolationFixtures.tenant(owner, TENANT_B, "cross-b");
            branchOfB = IsolationFixtures.branchIfAbsent(owner, TENANT_B, "B Only");
            IsolationFixtures.configurationIfAbsent(owner, TENANT_A);
            IsolationFixtures.configurationIfAbsent(owner, TENANT_B);
        }
    }

    private List<Operation> operations() {
        List<Operation> operations = new ArrayList<>();
        operations.add(new Operation("read another gym's branch",
                MockMvcRequestBuilders.get("/api/v1/branches/" + branchOfB)));
        operations.add(new Operation("edit another gym's branch",
                MockMvcRequestBuilders.patch("/api/v1/branches/" + branchOfB)
                        .contentType("application/json").content("{\"city\":\"Taken\"}")));
        operations.add(new Operation("deactivate another gym's branch",
                MockMvcRequestBuilders.post("/api/v1/branches/" + branchOfB + "/deactivate")));
        operations.add(new Operation("reactivate another gym's branch",
                MockMvcRequestBuilders.post("/api/v1/branches/" + branchOfB + "/reactivate")));
        operations.add(new Operation("assign a manager to another gym's branch",
                MockMvcRequestBuilders.put("/api/v1/branches/" + branchOfB + "/manager")
                        .contentType("application/json")
                        .content("{\"staffId\":\"" + UUID.randomUUID() + "\"}")));
        operations.add(new Operation("read another gym's branch through the internal contract",
                MockMvcRequestBuilders.get("/internal/v1/branches/" + branchOfB)));
        return operations;
    }

    private List<Operation> ownGymOperations() {
        return List.of(
                new Operation("read the gym", MockMvcRequestBuilders.get("/api/v1/tenant")),
                new Operation("rename the gym", MockMvcRequestBuilders.patch("/api/v1/tenant")
                        .contentType("application/json").content("{\"name\":\"Renamed by A\"}")),
                new Operation("read the gym's context", MockMvcRequestBuilders.get("/api/v1/tenant/context")),
                new Operation("read the gym's page", MockMvcRequestBuilders.get("/api/v1/tenant/page")),
                new Operation("change the gym's page", MockMvcRequestBuilders.put("/api/v1/tenant/page")
                        .contentType("application/json").content("{\"published\":true,\"description\":\"De A\"}")),
                new Operation("read the configuration", MockMvcRequestBuilders.get("/api/v1/configuration")),
                new Operation("change the configuration", MockMvcRequestBuilders.patch("/api/v1/configuration")
                        .contentType("application/json").content("{\"currency\":\"USD\"}")));
    }

    @Test
    @DisplayName("no operation reaches another gym's data, and none discloses that it exists")
    void noOperationReachesAnotherTenant() throws Exception {
        List<Operation> operations = operations();
        assumeFalse(operations.isEmpty(),
                "No tenant-facing operations exist yet; T060 adds the first ones");

        String tokenForA = TestTokens.forStaff(TENANT_A, UUID.randomUUID(),
                "branches.read", "branches.create", "branches.update",
                "configuration.read", "configuration.update", "tenant.read", "tenant.update");

        List<String> leaks = new ArrayList<>();
        for (Operation operation : operations) {
            MvcResult result = mockMvc.perform(
                            operation.request().header("Authorization", "Bearer " + tokenForA))
                    .andReturn();
            int status = result.getResponse().getStatus();
            if (status == 404) {
                continue;
            }
            leaks.add(operation.description() + " returned " + status
                    + (status == 403 ? " — a 403 discloses that the record exists" : ""));
        }
        assertThat(leaks)
                .as("every cross-tenant attempt must fail as 'not found'")
                .isEmpty();
    }

    @Test
    @DisplayName("a request with no token is refused, never defaulted to a tenant")
    void requestWithoutTokenIsRefused() throws Exception {
        List<Operation> operations = operations();
        assumeFalse(operations.isEmpty(),
                "No tenant-facing operations exist yet; T060 adds the first ones");

        operations.addAll(ownGymOperations());
        for (Operation operation : operations) {
            int status = mockMvc.perform(operation.request()).andReturn().getResponse().getStatus();
            assertThat(status)
                    .as("%s without a token must be refused", operation.description())
                    .isIn(401, 403);
        }
    }

    @Test
    @DisplayName("operations on the gym's own records act on the session's gym and leave the other untouched")
    void ownGymRecordsTouchOnlyTheSessionsGym() throws Exception {
        String tokenForA = TestTokens.forStaff(TENANT_A, UUID.randomUUID(),
                "configuration.read", "configuration.update", "tenant.read", "tenant.update");
        String nameOfB = read("SELECT name FROM tenants WHERE id = ?", TENANT_B);
        String currencyOfB = read("SELECT currency FROM configurations WHERE tenant_id = ?", TENANT_B);
        for (Operation operation : ownGymOperations()) {
            MvcResult result = mockMvc.perform(
                            operation.request().header("Authorization", "Bearer " + tokenForA))
                    .andReturn();
            assertThat(result.getResponse().getStatus())
                    .as("%s for the session's own gym", operation.description()).isEqualTo(200);
            assertThat(result.getResponse().getContentAsString())
                    .as("%s must show gym A's record", operation.description())
                    .doesNotContain(TENANT_B.toString(), read("SELECT slug FROM tenants WHERE id = ?", TENANT_B));
        }

        assertThat(read("SELECT name FROM tenants WHERE id = ?", TENANT_A)).isEqualTo("Renamed by A");
        assertThat(read("SELECT currency FROM configurations WHERE tenant_id = ?", TENANT_A)).isEqualTo("USD");
        assertThat(read("SELECT name FROM tenants WHERE id = ?", TENANT_B)).isEqualTo(nameOfB);
        assertThat(read("SELECT currency FROM configurations WHERE tenant_id = ?", TENANT_B)).isEqualTo(currencyOfB);
        assertThat(read("SELECT description FROM gym_pages WHERE tenant_id = ?", TENANT_A)).isEqualTo("De A");
        assertThat(read("SELECT count(*) FROM gym_pages WHERE tenant_id = ?", TENANT_B)).isEqualTo("0");
    }

    private static String read(String sql, UUID tenantId) throws SQLException {
        try (Connection owner = IsolationFixtures.owner(); PreparedStatement s = owner.prepareStatement(sql)) {
            s.setObject(1, tenantId);
            try (ResultSet rs = s.executeQuery()) {
                rs.next();
                return rs.getString(1);
            }
        }
    }

    @Test
    @DisplayName("the acting gym can reach its own branch, so the failures above mean something")
    void ownBranchIsReachable() throws Exception {
        UUID branchOfA;
        try (Connection owner = IsolationFixtures.owner()) {
            branchOfA = IsolationFixtures.branchIfAbsent(owner, TENANT_A, "A Only");
        }
        String tokenForA = TestTokens.forStaff(TENANT_A, UUID.randomUUID(), "branches.read");

        int status = mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/branches/" + branchOfA)
                        .header("Authorization", "Bearer " + tokenForA))
                .andReturn().getResponse().getStatus();

        assertThat(status)
                .as("if this is 404 the tenant is not being established at all")
                .isEqualTo(200);
    }

    record Operation(String description, MockHttpServletRequestBuilder request) {
    }
}
