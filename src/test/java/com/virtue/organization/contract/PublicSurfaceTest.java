package com.virtue.organization.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.virtue.organization.support.IntegrationTestBase;
import com.virtue.organization.support.TestTokens;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class PublicSurfaceTest extends IntegrationTestBase {

    private static final String PATH = "/public/v1/gyms/nadie/page";

    @Autowired
    private MockMvc mockMvc;

    private MockHttpServletResponse ask(MockHttpServletRequestBuilder request, String forwarded) throws Exception {
        return mockMvc.perform(request.header("X-Forwarded-For", forwarded)).andReturn().getResponse();
    }

    @Test
    @DisplayName("a source past its hour is told when to come back, whatever address it writes itself")
    void limitsTheSource() throws Exception {
        for (int i = 0; i < 600; i++) {
            assertThat(ask(get(PATH), "198.51.100." + i % 250 + ", 203.0.113.7").getStatus()).isEqualTo(404);
        }
        MockHttpServletResponse refused = ask(get(PATH), "198.51.100.99, 203.0.113.7");
        assertThat(refused.getStatus()).isEqualTo(429);
        assertThat(refused.getContentAsString()).contains("rate-limited");
        assertThat(Integer.parseInt(refused.getHeader("Retry-After"))).isBetween(3000, 3600);
        assertThat(refused.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(ask(get(PATH), "203.0.113.8").getStatus()).isEqualTo(404);
    }

    @Test
    @DisplayName("nothing is asked, nothing is kept: a token changes nothing and no cookie is set")
    void asksForNothing() throws Exception {
        MockHttpServletResponse response = ask(get(PATH).header("Authorization",
                "Bearer " + TestTokens.forStaff(UUID.randomUUID(), UUID.randomUUID())), "203.0.113.20");
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getHeader("Set-Cookie")).isNull();
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @Test
    @DisplayName("only reading is public")
    void onlyReads() throws Exception {
        assertThat(ask(post(PATH), "203.0.113.21").getStatus()).isIn(401, 403);
    }
}
