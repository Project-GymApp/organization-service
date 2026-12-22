package com.virtue.organization.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.virtue.organization.domain.tenant.Slug;
import com.virtue.organization.domain.tenant.Tenant;
import com.virtue.organization.domain.tenant.TenantProvisioningService;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

class GymPageSettingsTest extends IntegrationTestBase {

    private final ObjectMapper json = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TenantProvisioningService provisioning;

    private Tenant gym;
    private UUID staff;

    @BeforeEach
    void open() throws Exception {
        gym = aGym("Fuerza Gym");
        staff = UUID.randomUUID();
    }

    private Tenant aGym(String name) {
        Tenant opened = provisioning.provision(new Slug("page-" + UUID.randomUUID().toString().substring(0, 8)),
                name, null, "6041234567", "COP", "America/Bogota", new BigDecimal("50000"));
        state(opened.getId(), "ACTIVE", "COMPLETE");
        return opened;
    }

    private String bearer(String... permissions) {
        return "Bearer " + TestTokens.forStaff(gym.getId(), staff, permissions);
    }

    private MockHttpServletResponse save(String body) throws Exception {
        return mockMvc.perform(put("/api/v1/tenant/page").contentType("application/json").content(body)
                .header("Authorization", bearer("tenant.update"))).andReturn().getResponse();
    }

    private String branch(String name) throws Exception {
        String body = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/v1/branches").contentType("application/json")
                .content("{\"name\":\"" + name + "\",\"address\":\"Cra 1\",\"city\":\"Medellín\",\"phone\":\"604\"}")
                .header("Authorization", bearer("branches.create"))).andReturn().getResponse().getContentAsString();
        return (String) read(body).get("branchId");
    }

    private void close(String branchId) throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/v1/branches/" + branchId + "/deactivate")
                .header("Authorization", bearer("branches.update")));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> read(String body) {
        return json.readValue(body, Map.class);
    }

    @Test
    @DisplayName("a gym that never touched its page has it off, and reading it writes nothing")
    void offWithoutARow() throws Exception {
        MockHttpServletResponse response = mockMvc.perform(get("/api/v1/tenant/page")
                .header("Authorization", bearer("tenant.read"))).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(read(response.getContentAsString())).containsEntry("published", false)
                .containsEntry("description", null).containsEntry("whatsapp", null)
                .containsEntry("address", "/gimnasio/" + gym.getSlug());
        assertThat(rows("SELECT tenant_id::text FROM gym_pages WHERE tenant_id = ?")).isEmpty();
    }

    @Test
    @DisplayName("tenant.read reads, only tenant.update writes, and a client does neither")
    void permissions() throws Exception {
        String body = "{\"published\":true}";
        assertThat(mockMvc.perform(put("/api/v1/tenant/page").contentType("application/json").content(body)
                .header("Authorization", bearer("tenant.read"))).andReturn().getResponse().getStatus()).isEqualTo(403);
        assertThat(mockMvc.perform(get("/api/v1/tenant/page")
                .header("Authorization", bearer("branches.read"))).andReturn().getResponse().getStatus()).isEqualTo(403);
        assertThat(mockMvc.perform(get("/api/v1/tenant/page")
                .header("Authorization", "Bearer " + TestTokens.forClient(gym.getId(), UUID.randomUUID())))
                .andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("texts are trimmed, an empty one is none, and the number is kept in one form")
    void textsAreTidied() throws Exception {
        assertThat(read(save("{\"published\":true,\"description\":\"  Pesas y yoga \",\"whatsapp\":\" +57 300 123-4567 \"}")
                .getContentAsString())).containsEntry("description", "Pesas y yoga").containsEntry("whatsapp", "+573001234567");
        assertThat(read(save("{\"published\":true,\"description\":\" \",\"whatsapp\":\"\"}").getContentAsString()))
                .containsEntry("description", null).containsEntry("whatsapp", null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"+573001234567", "+14155550123", "+12345678", "+123456789012345"})
    @DisplayName("a possible number is kept")
    void possibleNumbers(String number) throws Exception {
        assertThat(save("{\"published\":false,\"whatsapp\":\"" + number + "\"}").getStatus()).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"3001234567", "+57300123456", "+5730012345678", "+0123456789", "+1234567", "+1234567890123456", "+57 300 ABC 4567"})
    @DisplayName("a number that cannot be is refused by its name, and nothing changes")
    void impossibleNumbers(String number) throws Exception {
        MockHttpServletResponse response = save("{\"published\":true,\"whatsapp\":\"" + number + "\"}");
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("validation-failed", "\"whatsapp: ");
        assertThat(rows("SELECT tenant_id::text FROM gym_pages WHERE tenant_id = ?")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"500, 200", "501, 400"})
    @DisplayName("a description has 500 characters at most")
    void descriptionLength(int length, int status) throws Exception {
        MockHttpServletResponse response = save("{\"published\":true,\"description\":\"" + "x".repeat(length) + "\"}");
        assertThat(response.getStatus()).isEqualTo(status);
        if (status == 400) {
            assertThat(response.getContentAsString()).contains("\"description: ");
        }
    }

    @Test
    @DisplayName("whether it is on must be said")
    void publishedIsRequired() throws Exception {
        MockHttpServletResponse response = save("{\"description\":\"x\"}");
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("\"published: ");
    }

    @Test
    @DisplayName("only turning it on or off is an event, and it names who did it")
    void eventsOnlyWhenSwitched() throws Exception {
        save("{\"published\":false,\"description\":\"a\"}");
        save("{\"published\":true,\"description\":\"a\"}");
        save("{\"published\":true,\"description\":\"b\"}");
        save("{\"published\":false,\"description\":\"b\"}");
        List<String> events = rows("SELECT payload::text FROM outbox WHERE tenant_id = ? "
                + "AND payload->>'eventType' = 'organization.page.changed' ORDER BY occurred_at");
        assertThat(events).hasSize(2);
        assertThat(events).allSatisfy(e -> assertThat(read(e)).containsEntry("actorType", "STAFF")
                .containsEntry("actorStaffId", staff.toString()));
        assertThat(events).extracting(e -> read(e).get("payload")).containsExactly(
                Map.of("tenantId", gym.getId().toString(), "published", true),
                Map.of("tenantId", gym.getId().toString(), "published", false));
    }

    @Test
    @DisplayName("the preview is what the public route answers, and the portal gets the contact")
    void previewIsThePage() throws Exception {
        branch("Centro");
        close(branch("Antigua"));
        Map<String, Object> saved = read(save("{\"published\":true,\"description\":\"Pesas\",\"whatsapp\":\"+573001234567\"}")
                .getContentAsString());
        String shown = mockMvc.perform(get("/public/v1/gyms/" + gym.getSlug() + "/page")).andReturn()
                .getResponse().getContentAsString();
        assertThat(saved.get("preview")).isEqualTo(read(shown));
        String context = mockMvc.perform(get("/api/v1/tenant/context")
                .header("Authorization", "Bearer " + TestTokens.forClient(gym.getId(), UUID.randomUUID())))
                .andReturn().getResponse().getContentAsString();
        assertThat(read(context)).containsEntry("whatsapp", "+573001234567").containsEntry("phone", "6041234567");
    }

    private List<String> rows(String sql) throws Exception {
        try (Connection owner = ownerConnection(); PreparedStatement s = owner.prepareStatement(sql)) {
            s.setObject(1, gym.getId());
            List<String> found = new ArrayList<>();
            try (ResultSet rs = s.executeQuery()) {
                while (rs.next()) {
                    found.add(rs.getString(1));
                }
            }
            return found;
        }
    }
}
