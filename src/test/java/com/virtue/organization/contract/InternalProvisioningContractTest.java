package com.virtue.organization.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.virtue.organization.support.IntegrationTestBase;
import com.virtue.organization.support.Stubs;
import com.virtue.organization.support.TestTokens;
import java.sql.Connection;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

/**
 * C27-C30 (010): the service-token forms of the operator's provisioning steps.
 * C21's five cases on each, then what each does.
 */
class InternalProvisioningContractTest extends IntegrationTestBase {

    private static final UUID SOME = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper json = new ObjectMapper();

    private static String slug() {
        return "sg-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private static String body(String slug) {
        return "{\"slug\":\"" + slug + "\",\"name\":\"Gimnasio Norte\",\"currency\":\"COP\","
                + "\"timezone\":\"America/Bogota\",\"enrollmentFee\":0}";
    }

    record Contract(String name, String method, String path, String scope, String other, String body) {
        @Override
        public String toString() {
            return name;
        }

        MockHttpServletRequestBuilder request() {
            MockHttpServletRequestBuilder b = switch (method) {
                case "POST" -> post(path);
                case "PUT" -> put(path);
                case "DELETE" -> delete(path);
                default -> get(path);
            };
            b.header("Idempotency-Key", "k-" + UUID.randomUUID());
            if (body != null) {
                b.contentType(MediaType.APPLICATION_JSON).content(body);
            }
            return b;
        }
    }

    static Stream<Contract> contracts() {
        return Stream.of(
                new Contract("C27", "POST", "/internal/v1/tenants", "organization:tenant-provision",
                        "organization:tenant-complete", body(slug())),
                new Contract("C28", "POST", "/internal/v1/tenants/" + SOME + "/complete",
                        "organization:tenant-complete", "organization:tenant-provision",
                        "{\"ownerStaffId\":\"" + UUID.randomUUID() + "\"}"),
                new Contract("C29 PUT", "PUT", "/internal/v1/tenants/" + SOME + "/suspensions/SUBSCRIPTION",
                        "organization:tenant-suspension", "organization:tenant-complete", null),
                new Contract("C29 DELETE", "DELETE", "/internal/v1/tenants/" + SOME + "/suspensions/SUBSCRIPTION",
                        "organization:tenant-suspension", "organization:tenant-complete", null),
                new Contract("C30", "GET", "/internal/v1/tenants/slug-check/some-code",
                        "organization:slug-check", "organization:tenant-status", null));
    }

    private int status(Contract c, String token) throws Exception {
        MockHttpServletRequestBuilder r = c.request();
        if (token != null) {
            r.header("Authorization", "Bearer " + token);
        }
        return mockMvc.perform(r).andReturn().getResponse().getStatus();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("contracts")
    @DisplayName("no token, a staff session, another audience or an expired token is 401")
    void unauthenticated(Contract c) throws Exception {
        assertThat(status(c, null)).as("no token").isEqualTo(401);
        assertThat(status(c, TestTokens.forStaff(SOME, UUID.randomUUID()))).as("staff session").isEqualTo(401);
        assertThat(status(c, TestTokens.forService("people", 300, c.scope()))).as("other audience").isEqualTo(401);
        assertThat(status(c, TestTokens.forService("organization", -120, c.scope()))).as("expired").isEqualTo(401);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("contracts")
    @DisplayName("a token without the contract's scope is 403; with it the contract answers")
    void scoped(Contract c) throws Exception {
        assertThat(status(c, TestTokens.forService("organization", 300, c.other()))).as("wrong scope").isEqualTo(403);
        assertThat(status(c, TestTokens.forService("organization", 300, c.scope()))).as("right scope")
                .isNotIn(401, 403);
    }

    private String bearer(String... scopes) {
        return "Bearer " + TestTokens.forService("organization", 300, scopes);
    }

    private MvcResult create(String key, String slug) throws Exception {
        return mockMvc.perform(post("/internal/v1/tenants").header("Authorization", bearer("organization:tenant-provision"))
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body(slug))).andReturn();
    }

    private UUID id(MvcResult r) throws Exception {
        return UUID.fromString(json.readTree(r.getResponse().getContentAsString()).get("tenantId").asString());
    }

    @Test
    @DisplayName("C27 creates once, replays its own key, and refuses the code to any other sign-up without naming the gym")
    void createIsIdempotentOnItsKey() throws Exception {
        String slug = slug();
        String key = "signup:" + UUID.randomUUID();
        MvcResult first = create(key, slug);
        assertThat(first.getResponse().getStatus()).isEqualTo(201);
        assertThat(first.getResponse().getContentAsString()).contains("TENANT_CREATED", "PROVISIONING");

        MvcResult replay = create(key, slug);
        assertThat(replay.getResponse().getStatus()).isEqualTo(200);
        assertThat(id(replay)).isEqualTo(id(first));

        MvcResult other = create("signup:" + UUID.randomUUID(), slug.toUpperCase());
        assertThat(other.getResponse().getStatus()).isEqualTo(409);
        assertThat(other.getResponse().getContentAsString()).doesNotContain(id(first).toString()).doesNotContain("Gimnasio");
    }

    @Test
    @DisplayName("C30 answers usable or not, with no reason and no detail about any gym")
    void slugCheck() throws Exception {
        String slug = slug();
        String token = bearer("organization:slug-check");
        String free = mockMvc.perform(get("/internal/v1/tenants/slug-check/" + slug).header("Authorization", token))
                .andReturn().getResponse().getContentAsString();
        assertThat(free).isEqualTo("{\"usable\":true}");
        create("signup:" + UUID.randomUUID(), slug);
        String taken = mockMvc.perform(get("/internal/v1/tenants/slug-check/" + slug.toUpperCase()).header("Authorization", token))
                .andReturn().getResponse().getContentAsString();
        assertThat(taken).isEqualTo("{\"usable\":false}");
        assertThat(mockMvc.perform(get("/internal/v1/tenants/slug-check/-bad-").header("Authorization", token))
                .andReturn().getResponse().getContentAsString()).isEqualTo("{\"usable\":false}");
    }

    private int complete(UUID tenant, UUID staff) throws Exception {
        return mockMvc.perform(post("/internal/v1/tenants/" + tenant + "/complete")
                        .header("Authorization", bearer("organization:tenant-complete"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"ownerStaffId\":\"" + staff + "\"}"))
                .andReturn().getResponse().getStatus();
    }

    @Test
    @DisplayName("C28 is refused without an active subscription, completes with one, and a repeat changes nothing")
    void completeNeedsASubscription() throws Exception {
        UUID tenant = id(create("signup:" + UUID.randomUUID(), slug()));
        UUID staff = UUID.randomUUID();
        Stubs.STAFF.put(staff, UUID.randomUUID());

        Stubs.SUBSCRIPTIONS.put(tenant, "NONE");
        MvcResult refused = mockMvc.perform(post("/internal/v1/tenants/" + tenant + "/complete")
                .header("Authorization", bearer("organization:tenant-complete"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"ownerStaffId\":\"" + staff + "\"}")).andReturn();
        assertThat(refused.getResponse().getStatus()).isEqualTo(422);
        assertThat(refused.getResponse().getContentAsString()).contains("subscription-missing");
        assertThat(state(tenant)).isEqualTo("TENANT_CREATED");

        Stubs.SUBSCRIPTIONS.put(tenant, "ACTIVE");
        assertThat(complete(tenant, staff)).isEqualTo(200);
        assertThat(state(tenant)).isEqualTo("COMPLETE");
        int calls = Stubs.C10_CALLS.get();
        assertThat(complete(tenant, staff)).isEqualTo(200);
        assertThat(Stubs.C10_CALLS.get()).as("a complete gym is not asked about again").isEqualTo(calls);
    }

    @Test
    @DisplayName("C28 refuses a person who is not active staff of the gym")
    void completeNeedsActiveStaff() throws Exception {
        UUID tenant = id(create("signup:" + UUID.randomUUID(), slug()));
        Stubs.SUBSCRIPTIONS.put(tenant, "ACTIVE");
        Stubs.STAFF.remove(UUID.fromString("00000000-0000-0000-0000-000000000009"));
        // No stub for this person: the real client has no key and fails closed.
        assertThat(complete(tenant, UUID.fromString("00000000-0000-0000-0000-000000000009"))).isEqualTo(503);
        assertThat(state(tenant)).isEqualTo("TENANT_CREATED");
    }

    @Test
    @DisplayName("the operator's complete asks C10 too: no gym is completed without a subscription by any route")
    void operatorCompleteNeedsASubscription() throws Exception {
        UUID tenant = id(create("signup:" + UUID.randomUUID(), slug()));
        advance(tenant);
        Stubs.SUBSCRIPTIONS.put(tenant, "CANCELLED");
        assertThat(operatorComplete(tenant)).isEqualTo(422);
        Stubs.SUBSCRIPTIONS.put(tenant, "ACTIVE");
        assertThat(operatorComplete(tenant)).isEqualTo(200);
        assertThat(state(tenant)).isEqualTo("COMPLETE");
    }

    private int operatorComplete(UUID tenant) throws Exception {
        var http = java.net.http.HttpClient.newHttpClient();
        return http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(
                        "http://localhost:" + OPERATOR_PORT + "/operator/v1/tenants/" + tenant + "/complete"))
                .header("X-Operator-Credential", OPERATOR_CREDENTIAL)
                .POST(java.net.http.HttpRequest.BodyPublishers.noBody()).build(),
                java.net.http.HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    private int suspension(String method, UUID tenant, String cause) throws Exception {
        var b = method.equals("PUT") ? put("/internal/v1/tenants/" + tenant + "/suspensions/" + cause)
                : delete("/internal/v1/tenants/" + tenant + "/suspensions/" + cause);
        return mockMvc.perform(b.header("Authorization", bearer("organization:tenant-suspension")))
                .andReturn().getResponse().getStatus();
    }

    @Test
    @DisplayName("C29: a gym with two causes stays suspended when one lifts; events only on the transition")
    void suspensionsHaveCauses() throws Exception {
        UUID tenant = id(create("signup:" + UUID.randomUUID(), slug()));
        advance(tenant);
        Stubs.SUBSCRIPTIONS.put(tenant, "ACTIVE");
        operatorComplete(tenant);

        assertThat(suspension("PUT", tenant, "SUBSCRIPTION")).isEqualTo(204);
        assertThat(suspension("PUT", tenant, "SUBSCRIPTION")).as("idempotent").isEqualTo(204);
        assertThat(status(tenant)).isEqualTo("SUSPENDED");
        assertThat(suspension("PUT", tenant, "OPERATOR")).isEqualTo(204);
        assertThat(events(tenant, "organization.tenant.suspended")).as("a second cause is no news").isEqualTo(1);

        assertThat(suspension("DELETE", tenant, "SUBSCRIPTION")).isEqualTo(204);
        assertThat(status(tenant)).as("the operator's suspension remains").isEqualTo("SUSPENDED");
        assertThat(events(tenant, "organization.tenant.reactivated")).isZero();

        assertThat(suspension("DELETE", tenant, "OPERATOR")).isEqualTo(204);
        assertThat(status(tenant)).isEqualTo("ACTIVE");
        assertThat(events(tenant, "organization.tenant.reactivated")).isEqualTo(1);
        assertThat(suspension("DELETE", tenant, "OPERATOR")).as("lifting twice is harmless").isEqualTo(204);
        assertThat(events(tenant, "organization.tenant.reactivated")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM tenant_suspensions WHERE tenant_id = '" + tenant + "'")).as("closed, never deleted").isEqualTo(2);
        assertThat(suspension("PUT", UUID.randomUUID(), "SUBSCRIPTION")).isEqualTo(404);
    }

    private String state(UUID tenant) throws Exception {
        return text("SELECT provisioning_state FROM tenants WHERE id = '" + tenant + "'");
    }

    private String status(UUID tenant) throws Exception {
        return text("SELECT status FROM tenants WHERE id = '" + tenant + "'");
    }

    private int events(UUID tenant, String type) throws Exception {
        return count("SELECT count(*) FROM outbox WHERE tenant_id = '" + tenant + "' AND event_type = '" + type + "'");
    }

    private int count(String sql) throws Exception {
        return Integer.parseInt(text(sql));
    }

    private String text(String sql) throws Exception {
        try (Connection c = ownerConnection(); var st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getString(1);
        }
    }
}
