package com.virtue.organization.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.virtue.organization.domain.tenant.Slug;
import com.virtue.organization.domain.tenant.Tenant;
import com.virtue.organization.domain.tenant.TenantProvisioningService;
import com.virtue.organization.support.IntegrationTestBase;
import com.virtue.organization.support.TestTokens;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

class PublicPageContractTest extends IntegrationTestBase {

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

    private MockHttpServletResponse shown(String slug, String rest) throws Exception {
        return mockMvc.perform(get("/public/v1/gyms/" + slug + "/page" + rest)).andReturn().getResponse();
    }

    private MockHttpServletResponse internal(String slug) throws Exception {
        return mockMvc.perform(get("/internal/v1/tenants/by-slug/" + slug + "/page")
                .header("Authorization", TestTokens.serviceBearer())).andReturn().getResponse();
    }

    @Test
    @DisplayName("the page has the contract's fields and no other, open branches only, by any spelling of the code")
    @SuppressWarnings("unchecked")
    void exactFields() throws Exception {
        String centro = branch("Centro");
        close(branch("Antigua"));
        save("{\"published\":true,\"description\":\"Pesas\",\"whatsapp\":\"+573001234567\"}");
        MockHttpServletResponse response = shown(gym.getSlug().toUpperCase(), "");
        assertThat(response.getStatus()).isEqualTo(200);
        Map<String, Object> page = read(response.getContentAsString());
        assertThat(page.keySet()).containsExactlyInAnyOrder("slug", "name", "logo", "description", "whatsapp",
                "phone", "currency", "enrollmentFee", "branches");
        assertThat(page).containsEntry("slug", gym.getSlug()).containsEntry("name", "Fuerza Gym")
                .containsEntry("phone", "6041234567").containsEntry("currency", "COP");
        assertThat((List<Map<String, Object>>) page.get("branches")).containsExactly(Map.of("branchId", centro,
                "name", "Centro", "address", "Cra 1", "city", "Medellín", "phone", "604"));
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("Set-Cookie")).isNull();
    }

    @Test
    @DisplayName("C37 names the gym, its time zone and its open branches")
    void internalFields() throws Exception {
        String centro = branch("Centro");
        close(branch("Antigua"));
        save("{\"published\":true}");
        assertThat(read(internal(gym.getSlug()).getContentAsString())).isEqualTo(Map.of(
                "tenantId", gym.getId().toString(), "slug", gym.getSlug(), "name", "Fuerza Gym",
                "timezone", "America/Bogota", "activeBranchIds", List.of(centro)));
    }

    @Test
    @DisplayName("unknown, off, suspended and unfinished are one answer, inside and outside")
    void oneAnswer() throws Exception {
        String path = gym.getSlug();
        String unknown = answer(path.replace("page-", "nada-"));
        assertThat(unknown).contains("404", "page-not-found");
        assertThat(answer(path)).as("never touched").isEqualTo(unknown);
        save("{\"published\":true}");
        assertThat(shown(path, "").getStatus()).isEqualTo(200);
        for (String[] state : new String[][] {{"SUSPENDED", "COMPLETE"}, {"PROVISIONING", "OWNER_ASSIGNED"}}) {
            state(gym.getId(), state[0], state[1]);
            assertThat(answer(path)).as(state[0]).isEqualTo(unknown);
        }
        state(gym.getId(), "ACTIVE", "COMPLETE");
        save("{\"published\":false}");
        assertThat(answer(path)).as("off").isEqualTo(unknown);
    }

    private String answer(String slug) throws Exception {
        StringBuilder all = new StringBuilder();
        for (MockHttpServletResponse r : List.of(shown(slug, ""), shown(slug, "/head"), internal(slug))) {
            Map<String, Object> body = read(r.getContentAsString());
            body.remove("correlationId");
            body.remove("instance");
            all.append(r.getStatus()).append(body).append(r.getHeaderNames().stream()
                    .filter(h -> !h.equals("X-Correlation-Id")).sorted().toList());
        }
        return all.toString();
    }

    @Test
    @DisplayName("the head escapes what the gym wrote, so it stays text")
    void headIsEscaped() throws Exception {
        gym = aGym("Pesas \"&\" <b>Más</b> <!--# include virtual=\"/x\" -->");
        save("{\"published\":true,\"description\":\"Línea 1\\nLínea 2 <script>\"}");
        MockHttpServletResponse response = shown(gym.getSlug(), "/head");
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("text/html;charset=UTF-8");
        String head = response.getContentAsString();
        assertThat(head).contains("<title>Pesas &quot;&amp;&quot; &lt;b&gt;Más&lt;/b&gt; &lt;!--# include virtual=&quot;/x&quot; --&gt;</title>",
                "content=\"Línea 1 Línea 2 &lt;script&gt;\"", "<meta name=\"robots\" content=\"index\">",
                "content=\"https://virtue.test/gimnasio/" + gym.getSlug() + "\"");
        assertThat(head).doesNotContain("<b>", "<script", "<!--");
    }
}
