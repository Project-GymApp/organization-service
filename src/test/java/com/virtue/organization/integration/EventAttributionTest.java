package com.virtue.organization.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.virtue.organization.domain.tenant.Slug;
import com.virtue.organization.domain.tenant.SuspensionCause;
import com.virtue.organization.domain.tenant.Tenant;
import com.virtue.organization.domain.tenant.TenantProvisioningService;
import com.virtue.organization.domain.tenant.TenantSuspensionService;
import com.virtue.organization.support.IntegrationTestBase;
import com.virtue.organization.support.TestTokens;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

/**
 * Every event names its actor as the shared envelope requires, and update events say which fields changed - never their
 * values. Audit sets aside an event that fails either, so a gap here is a gap in
 * every gym's trail.
 */
class EventAttributionTest extends IntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TenantProvisioningService provisioning;

    @Autowired
    private TenantSuspensionService suspensions;

    private final ObjectMapper json = new ObjectMapper();

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> events(UUID tenantId) throws Exception {
        List<Map<String, Object>> found = new ArrayList<>();
        try (Connection owner = ownerConnection();
                PreparedStatement query = owner.prepareStatement(
                        "SELECT payload::text FROM outbox WHERE tenant_id = ? ORDER BY occurred_at")) {
            query.setObject(1, tenantId);
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    found.add(json.readValue(rows.getString(1), Map.class));
                }
            }
        }
        return found;
    }

    private List<Map<String, Object>> ofType(UUID tenantId, String eventType) throws Exception {
        return events(tenantId).stream().filter(e -> eventType.equals(e.get("eventType"))).toList();
    }

    @SuppressWarnings("unchecked")
    private static List<String> changed(Map<String, Object> event) {
        return (List<String>) ((Map<String, Object>) event.get("payload")).get("changedFields");
    }

    @Test
    @DisplayName("staff actions name the staff member from the session; a service's name the system")
    void actorsAreAttributed() throws Exception {
        Tenant gym = provisioning.provision(new Slug("attr-" + UUID.randomUUID().toString().substring(0, 8)),
                "Gym", null, null, "COP", "America/Bogota", new BigDecimal("50000"));
        UUID staff = UUID.randomUUID();
        String bearer = "Bearer " + TestTokens.forStaff(gym.getId(), staff,
                "branches.create", "branches.update", "configuration.update", "tenant.update");

        String created = mockMvc.perform(post("/api/v1/branches").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Norte\"}"))
                .andReturn().getResponse().getContentAsString();
        String branchId = (String) json.readValue(created, Map.class).get("branchId");
        mockMvc.perform(patch("/api/v1/branches/" + branchId).header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"city\":\"Bogota\",\"phone\":\"+57\"}"));
        mockMvc.perform(post("/api/v1/branches/" + branchId + "/deactivate").header("Authorization", bearer));
        mockMvc.perform(post("/api/v1/branches/" + branchId + "/reactivate").header("Authorization", bearer));
        mockMvc.perform(patch("/api/v1/configuration").header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"enrollmentFee\":60000}"));
        mockMvc.perform(patch("/api/v1/tenant").header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Gym Norte\"}"));

        // A service's work, outside any staff session: attributed to the system.
        suspensions.openCause(gym.getId(), SuspensionCause.SUBSCRIPTION);

        List<Map<String, Object>> all = events(gym.getId());
        List<Map<String, Object>> byStaff = all.stream()
                .filter(e -> !"organization.tenant.suspended".equals(e.get("eventType")))
                .toList();

        assertThat(byStaff).extracting(e -> e.get("eventType")).contains(
                "organization.branch.created", "organization.branch.updated",
                "organization.branch.deactivated", "organization.configuration.changed",
                "organization.tenant.updated");
        assertThat(byStaff).allSatisfy(e -> {
            assertThat(e.get("actorType")).isEqualTo("STAFF");
            assertThat(e.get("actorStaffId")).isEqualTo(staff.toString());
        });

        Map<String, Object> suspended = ofType(gym.getId(), "organization.tenant.suspended").getFirst();
        assertThat(suspended.get("actorType")).isEqualTo("SYSTEM");
        assertThat(suspended).containsEntry("actorStaffId", null);
    }

    @Test
    @DisplayName("update events list exactly the changed fields, and nothing is published for no change")
    void updatesSayWhatChanged() throws Exception {
        Tenant gym = provisioning.provision(new Slug("chg-" + UUID.randomUUID().toString().substring(0, 8)),
                "Gym", null, null, "COP", "America/Bogota", new BigDecimal("50000"));
        String bearer = "Bearer " + TestTokens.forStaff(gym.getId(), UUID.randomUUID(),
                "branches.create", "branches.update", "tenant.update");

        String created = mockMvc.perform(post("/api/v1/branches").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Sur\",\"city\":\"Cali\"}"))
                .andReturn().getResponse().getContentAsString();
        String branchId = (String) json.readValue(created, Map.class).get("branchId");

        // city repeats its current value: only phone changed.
        mockMvc.perform(patch("/api/v1/branches/" + branchId).header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"city\":\"Cali\",\"phone\":\"+57 300\"}"));
        // Nothing changes at all.
        mockMvc.perform(patch("/api/v1/branches/" + branchId).header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"city\":\"Cali\"}"));
        mockMvc.perform(patch("/api/v1/tenant").header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"+57 1\"}"));

        List<Map<String, Object>> updates = ofType(gym.getId(), "organization.branch.updated");
        assertThat(updates).hasSize(1);
        assertThat(changed(updates.getFirst())).containsExactly("phone");
        assertThat(updates.getFirst().toString()).doesNotContain("+57 300");

        Map<String, Object> tenantUpdate = ofType(gym.getId(), "organization.tenant.updated").getFirst();
        assertThat(changed(tenantUpdate)).containsExactly("phone");
    }
}
