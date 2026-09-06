package com.virtue.organization.isolation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import com.virtue.organization.support.IntegrationTestBase;
import com.virtue.organization.support.TestTokens;
import java.sql.Connection;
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

/**
 * The suite spec FR-045 and SC-001 require: authenticated as gym A, attempt every
 * operation this service offers against gym B's identifiers, and require every
 * attempt to fail.
 *
 * <h2>It grows with the surface</h2>
 * Each story phase appends its own operations to {@link #operations()} as they
 * are built — branches in T060, configuration in T068, the internal contracts in
 * T077. Auditing isolation once at the end would mean discovering a leak after
 * everything already depends on the shape that caused it.
 *
 * <h2>Why it skips rather than passes while empty</h2>
 * No tenant-facing endpoint exists yet: this phase built the mechanism, and the
 * operator surface is not tenant-scoped. An empty list would make these tests
 * pass while proving nothing, and a green test that asserts nothing is worse
 * than a visibly skipped one. They activate the moment T060 adds the first
 * operation.
 *
 * <h2>Why 404 and never 403</h2>
 * A {@code 403} tells the caller the record exists and belongs to someone else,
 * which is itself a cross-tenant disclosure (spec FR-044). Under row-level
 * security the application usually cannot tell the difference either — the row is
 * simply not there — which is the mechanism working as intended.
 */
class CrossTenantSuite extends IntegrationTestBase {

    private static final UUID TENANT_A = IsolationFixtures.TENANT_A;
    private static final UUID TENANT_B = IsolationFixtures.TENANT_B;

    /** A branch belonging to gym B, for gym A to fail to reach. */
    private static UUID branchOfB;

    @Autowired
    private MockMvc mockMvc;

    @BeforeEach
    void seed() throws SQLException {
        try (Connection owner = IsolationFixtures.owner()) {
            IsolationFixtures.tenant(owner, TENANT_A, "cross-a");
            IsolationFixtures.tenant(owner, TENANT_B, "cross-b");
            branchOfB = IsolationFixtures.branchIfAbsent(owner, TENANT_B, "B Only");
        }
    }

    /**
     * Every tenant-facing operation, paired with an identifier belonging to the
     * other gym. Each story phase appends its own entries here.
     */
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
        operations.add(new Operation("read the gym's own configuration",
                MockMvcRequestBuilders.get("/api/v1/configuration")));
        operations.add(new Operation("change the gym's own configuration",
                MockMvcRequestBuilders.patch("/api/v1/configuration")
                        .contentType("application/json").content("{\"currency\":\"USD\"}")));
        return operations;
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

        for (Operation operation : operations) {
            int status = mockMvc.perform(operation.request()).andReturn().getResponse().getStatus();
            assertThat(status)
                    .as("%s without a token must be refused", operation.description())
                    .isIn(401, 403);
        }
    }

    /**
     * The control this suite needs to mean anything.
     *
     * <p>Every assertion above is that an operation fails. If the tenant were
     * never established — which happened once, when the tenant filter was
     * anchored after a filter a resource server chain does not contain — every
     * operation would fail for that reason instead, and the suite would pass
     * while proving nothing.
     */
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

    /** One operation under test, and a readable name for the failure message. */
    record Operation(String description, MockHttpServletRequestBuilder request) {
    }
}
