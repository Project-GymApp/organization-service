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
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

class TenantContextContractTest extends IntegrationTestBase {

    private final ObjectMapper json = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TenantProvisioningService provisioning;

    @Test
    @DisplayName("a session with no permission reads its gym's context, with exactly the contract's fields")
    void anySessionReadsItsContext() throws Exception {
        Tenant gym = aGym("Gimnasio Norte", "COP", "America/Bogota");

        MvcResult result = mockMvc.perform(get("/api/v1/tenant/context")
                        .header("Authorization", "Bearer " + TestTokens.withoutPermissions(gym.getId())))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(result.getResponse().getHeader("Cache-Control")).isEqualTo("max-age=300, private");
        Map<String, Object> body = json.readValue(result.getResponse().getContentAsString(), Map.class);
        assertThat(body.keySet()).containsExactlyInAnyOrder("slug", "name", "logo", "currency", "timezone",
                "whatsapp", "phone");
        assertThat(body.get("slug")).isEqualTo(gym.getSlug());
        assertThat(body.get("name")).isEqualTo("Gimnasio Norte");
        assertThat(body.get("logo")).isNull();
        assertThat(body.get("currency")).isEqualTo("COP");
        assertThat(body.get("timezone")).isEqualTo("America/Bogota");
        assertThat(body.get("whatsapp")).isNull();
    }

    @Test
    @DisplayName("each gym's session sees its own gym, never the other's")
    void twoGymsAreIsolated() throws Exception {
        Tenant first = aGym("Primero", "COP", "America/Bogota");
        Tenant second = aGym("Segundo", "USD", "America/New_York");

        assertThat(contextOf(first).get("name")).isEqualTo("Primero");
        Map<String, Object> other = contextOf(second);
        assertThat(other.get("name")).isEqualTo("Segundo");
        assertThat(other.get("currency")).isEqualTo("USD");
        assertThat(other.get("timezone")).isEqualTo("America/New_York");
    }

    @Test
    @DisplayName("013: a client session reads its gym's context; every staff route refuses it with 401")
    void clientSessionReadsOnlyTheContext() throws Exception {
        Tenant gym = aGym("Gimnasio Norte", "COP", "America/Bogota");
        String client = "Bearer " + TestTokens.forClient(gym.getId(), UUID.randomUUID());

        MvcResult context = mockMvc.perform(get("/api/v1/tenant/context").header("Authorization", client)).andReturn();
        assertThat(context.getResponse().getStatus()).isEqualTo(200);
        assertThat(json.readValue(context.getResponse().getContentAsString(), Map.class).get("name")).isEqualTo("Gimnasio Norte");

        MvcResult page = mockMvc.perform(get("/api/v1/page-gym").header("Authorization", client)).andReturn();
        assertThat(page.getResponse().getStatus()).isEqualTo(200);
        Map<String, Object> shown = json.readValue(page.getResponse().getContentAsString(), Map.class);
        assertThat(shown.keySet()).containsExactlyInAnyOrder("slug", "name", "logo", "description", "whatsapp",
                "phone", "currency", "enrollmentFee", "branches");
        assertThat(shown.get("slug")).isEqualTo(gym.getSlug());

        for (String staffRoute : new String[] {"/api/v1/tenant", "/api/v1/tenant/page", "/api/v1/branches", "/api/v1/configuration"}) {
            int status = mockMvc.perform(get(staffRoute).header("Authorization", client)).andReturn().getResponse().getStatus();
            assertThat(status).as(staffRoute).isEqualTo(401);
        }
        assertThat(changesThePage(client)).isEqualTo(401);
    }

    @Test
    @DisplayName("015 FR-023: an operator of Virtue is nobody in a gym: no staff, client or service route takes their token")
    void operatorIsRefused() throws Exception {
        String operator = "Bearer " + TestTokens.forOperator(UUID.randomUUID());

        for (String route : guarded()) {
            int status = mockMvc.perform(get(route).header("Authorization", operator)).andReturn().getResponse().getStatus();
            assertThat(status).as(route).isEqualTo(401);
        }
        assertThat(changesThePage(operator)).isEqualTo(401);
    }

    @Test
    @DisplayName("no session is refused with 401")
    void noSessionIsRefused() throws Exception {
        for (String route : guarded()) {
            int status = mockMvc.perform(get(route)).andReturn().getResponse().getStatus();
            assertThat(status).as(route).isEqualTo(401);
        }
        assertThat(changesThePage(null)).isEqualTo(401);
    }

    private static String[] guarded() {
        return new String[] {"/api/v1/tenant/context", "/api/v1/page-gym", "/api/v1/tenant", "/api/v1/tenant/page",
                "/api/v1/branches", "/api/v1/configuration", "/internal/v1/tenants/" + UUID.randomUUID() + "/identity",
                "/internal/v1/tenants/by-slug/nadie/page"};
    }

    private int changesThePage(String authorization) throws Exception {
        MockHttpServletRequestBuilder change = put("/api/v1/tenant/page").contentType(MediaType.APPLICATION_JSON)
                .content("{\"published\":true}");
        return mockMvc.perform(authorization == null ? change : change.header("Authorization", authorization))
                .andReturn().getResponse().getStatus();
    }

    private Map<String, Object> contextOf(Tenant gym) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/tenant/context")
                        .header("Authorization", "Bearer " + TestTokens.withoutPermissions(gym.getId())))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return json.readValue(result.getResponse().getContentAsString(), Map.class);
    }

    private Tenant aGym(String name, String currency, String timezone) {
        return provisioning.provision(new Slug("ctx-" + UUID.randomUUID().toString().substring(0, 8)),
                name, null, null, currency, timezone, new BigDecimal("50000"));
    }
}
