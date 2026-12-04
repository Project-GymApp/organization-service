package com.virtue.organization.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.virtue.organization.domain.branch.Branch;
import com.virtue.organization.domain.branch.BranchService;
import com.virtue.organization.domain.tenant.Slug;
import com.virtue.organization.domain.tenant.Tenant;
import com.virtue.organization.domain.tenant.TenantProvisioningService;
import com.virtue.organization.security.InternalTenantHeaderFilter;
import com.virtue.organization.security.TenantContext;
import com.virtue.organization.support.IntegrationTestBase;
import com.virtue.organization.support.TestTokens;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * Contract C23 (009) - every branch of a gym for Reporting, open and closed, by
 * name, on a service token naming the gym in {@code X-Virtue-Tenant-Id}.
 */
class BranchListContractTest extends IntegrationTestBase {

    private static UUID gymA;
    private static UUID gymB;

    private final ObjectMapper json = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BranchService branches;

    @Autowired
    private TenantProvisioningService provisioning;

    @Autowired
    private TransactionTemplate transactions;

    @BeforeEach
    void seed() {
        if (gymA != null) {
            return;
        }
        gymA = aGym();
        gymB = aGym();
        Branch closed = as(gymA, () -> branches.open("Sede Sur", "Cra 1", "Cali", "s@b.com", "+57", 50));
        as(gymA, () -> branches.open("Sede Centro", "Cra 2", "Bogota", "c@b.com", "+57", 50));
        as(gymA, () -> branches.open("Sede Norte", "Cra 3", "Bogota", "n@b.com", "+57", 50));
        as(gymA, () -> branches.deactivate(closed.getId()));
        as(gymB, () -> branches.open("Otra Sede", "Cra 9", "Medellin", "o@b.com", "+57", 50));
    }

    @Test
    @DisplayName("lists every branch, open and closed, by name, with exactly the contract's fields")
    void listsByName() throws Exception {
        Map<String, Object> page = read(gymA, get("/internal/v1/branches"));

        List<Map<String, Object>> items = items(page);
        assertThat(items).extracting(i -> i.get("name"))
                .containsExactly("Sede Centro", "Sede Norte", "Sede Sur");
        assertThat(items).extracting(i -> i.get("status")).containsExactly("ACTIVE", "ACTIVE", "INACTIVE");
        for (Map<String, Object> item : items) {
            assertThat(item.keySet()).containsExactlyInAnyOrder("branchId", "name", "status", "city");
        }
        assertThat(page.get("nextCursor")).isNull();
    }

    @Test
    @DisplayName("pages by limit and cursor")
    void pages() throws Exception {
        Map<String, Object> first = read(gymA, get("/internal/v1/branches").param("limit", "2"));
        Map<String, Object> second = read(gymA, get("/internal/v1/branches").param("limit", "2")
                .param("cursor", (String) first.get("nextCursor")));

        List<Object> names = new ArrayList<>();
        items(first).forEach(i -> names.add(i.get("name")));
        items(second).forEach(i -> names.add(i.get("name")));
        assertThat(names).containsExactly("Sede Centro", "Sede Norte", "Sede Sur");
        assertThat(second.get("nextCursor")).isNull();
    }

    @Test
    @DisplayName("another gym's branches never appear")
    void otherGymsAbsent() throws Exception {
        assertThat(items(read(gymB, get("/internal/v1/branches"))))
                .extracting(i -> i.get("name")).containsExactly("Otra Sede");
    }

    @Test
    @DisplayName("refuses a missing or malformed gym header, limit or cursor")
    void refusesMalformed() throws Exception {
        assertThat(mockMvc.perform(get("/internal/v1/branches")
                        .header("Authorization", TestTokens.serviceBearer()))
                .andReturn().getResponse().getStatus()).as("no gym").isEqualTo(400);
        assertThat(status(gymA, get("/internal/v1/branches").param("limit", "201"))).isEqualTo(400);
        assertThat(status(gymA, get("/internal/v1/branches").param("cursor", "x"))).isEqualTo(400);
    }

    @Test
    @DisplayName("C5 still takes a staff session, not a service token")
    void c5Unchanged() throws Exception {
        String someBranch = (String) items(read(gymA, get("/internal/v1/branches"))).get(0).get("branchId");
        assertThat(mockMvc.perform(get("/internal/v1/branches/" + someBranch)
                        .header("Authorization", "Bearer " + TestTokens.forStaff(gymA, UUID.randomUUID(), "branches.read")))
                .andReturn().getResponse().getStatus()).isEqualTo(200);
    }

    private UUID aGym() {
        Tenant gym = provisioning.provision(new Slug("c23-" + UUID.randomUUID().toString().substring(0, 8)),
                "Gym", null, null, "COP", "America/Bogota", new BigDecimal("50000"));
        return gym.getId();
    }

    private <T> T as(UUID tenantId, Supplier<T> work) {
        TenantContext.set(tenantId);
        try {
            return transactions.execute(status -> work.get());
        } finally {
            TenantContext.clear();
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> items(Map<String, Object> page) {
        return (List<Map<String, Object>>) page.get("items");
    }

    private Map<String, Object> read(UUID gym, MockHttpServletRequestBuilder request) throws Exception {
        MvcResult result = internal(gym, request);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return json.readValue(result.getResponse().getContentAsString(), Map.class);
    }

    private int status(UUID gym, MockHttpServletRequestBuilder request) throws Exception {
        return internal(gym, request).getResponse().getStatus();
    }

    private MvcResult internal(UUID gym, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header("Authorization", TestTokens.serviceBearer())
                .header(InternalTenantHeaderFilter.TENANT_HEADER, gym.toString())).andReturn();
    }
}
