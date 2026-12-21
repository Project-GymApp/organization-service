package com.virtue.organization.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.virtue.organization.support.IntegrationTestBase;
import com.virtue.organization.support.TestTokens;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** An operator finds a gym, sees it, suspends it with a reason and lifts that (015, US6). */
class OperatorGymsTest extends IntegrationTestBase {

    private static final String BASE = "http://localhost:" + OPERATOR_PORT + "/operator/v1/tenants";

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();
    private final UUID operator = UUID.randomUUID();
    /** In every name of this test, so another test's gyms never answer its searches. */
    private final String mark = UUID.randomUUID().toString().substring(0, 8);

    private record Answer(int status, JsonNode body) {
    }

    private Answer send(HttpRequest.Builder request) throws Exception {
        HttpResponse<String> response = http.send(request
                .header("Authorization", "Bearer " + TestTokens.forOperator(operator))
                .header("Content-Type", "application/json").build(), HttpResponse.BodyHandlers.ofString());
        return new Answer(response.statusCode(),
                response.body().isBlank() ? json.createObjectNode() : json.readTree(response.body()));
    }

    private Answer post(String path, String body) throws Exception {
        return send(HttpRequest.newBuilder(URI.create(BASE + path))
                .POST(body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body)));
    }

    private Answer detail(UUID gym) throws Exception {
        return send(HttpRequest.newBuilder(URI.create(BASE + "/" + gym)).GET());
    }

    private List<String> names(String body) throws Exception {
        Answer answer = post("/search", body);
        assertThat(answer.status()).as(answer.body().toString()).isEqualTo(200);
        List<String> found = new ArrayList<>();
        answer.body().get("items").forEach(item -> found.add(item.get("name").asString()));
        return found;
    }

    /** What a search finds among this test's own gyms. */
    private List<String> matches(String text) throws Exception {
        return names(json.writeValueAsString(java.util.Map.of("text", text)))
                .stream().filter(name -> name.endsWith(mark)).toList();
    }

    private UUID gym(String name, String status) throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection owner = ownerConnection(); PreparedStatement insert = owner.prepareStatement("""
                INSERT INTO tenants (id, slug, name, status, provisioning_state, owner_user_id, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, clock_timestamp(), clock_timestamp())""")) {
            boolean settingUp = "PROVISIONING".equals(status);
            insert.setObject(1, id);
            insert.setString(2, "g-" + id.toString().substring(0, 13));
            insert.setString(3, name + " " + mark);
            insert.setString(4, status);
            insert.setString(5, settingUp ? "TENANT_CREATED" : "COMPLETE");
            insert.setObject(6, settingUp ? null : UUID.randomUUID());
            insert.executeUpdate();
        }
        return id;
    }

    private void owner(String sql) throws Exception {
        try (Connection owner = ownerConnection(); var statement = owner.createStatement()) {
            statement.execute(sql);
        }
    }

    private List<JsonNode> events(UUID gym) throws Exception {
        List<JsonNode> found = new ArrayList<>();
        try (Connection owner = ownerConnection(); var rows = owner.createStatement().executeQuery(
                "SELECT payload::text FROM outbox WHERE tenant_id = '" + gym + "' ORDER BY occurred_at")) {
            while (rows.next()) {
                found.add(json.readTree(rows.getString(1)));
            }
        }
        return found;
    }

    @Test
    @DisplayName("a gym is found by part of its name or code, whatever its accents and case")
    void searchIgnoresAccentsAndCase() throws Exception {
        UUID gym = gym("Energía Ñandú", "ACTIVE");
        String name = "Energía Ñandú " + mark;

        for (String text : List.of("energia", "ENERGÍA", "gía ñan", "nandu", "  Energi\u0301a  ",
                gym.toString().substring(3, 12))) {
            assertThat(matches(text)).as(text).containsExactly(name);
        }
        assertThat(matches("energias")).isEmpty();
    }

    @Test
    @DisplayName("% and _ are characters like any other")
    void wildcardsAreOrdinary() throws Exception {
        gym("Cien % Fuerte", "ACTIVE");
        gym("Bajo_Cero", "ACTIVE");
        gym("Normal", "ACTIVE");

        assertThat(matches("%")).containsExactly("Cien % Fuerte " + mark);
        assertThat(matches("o_c")).containsExactly("Bajo_Cero " + mark);
        assertThat(matches("\\")).isEmpty();
    }

    @Test
    @DisplayName("state and a list of gyms narrow the search, and an empty list matches nothing")
    void filters() throws Exception {
        UUID active = gym("Uno", "ACTIVE");
        gym("Dos", "SUSPENDED");
        gym("Tres", "PROVISIONING");

        assertThat(names("{\"text\":\"" + mark + "\"}"))
                .as("newest first").containsExactly("Tres " + mark, "Dos " + mark, "Uno " + mark);
        assertThat(names("{\"text\":\"" + mark + "\",\"status\":\"SUSPENDED\"}")).containsExactly("Dos " + mark);
        assertThat(names("{\"tenantIds\":[\"" + active + "\",\"" + UUID.randomUUID() + "\"]}"))
                .containsExactly("Uno " + mark);
        assertThat(names("{\"tenantIds\":[]}")).isEmpty();
    }

    @Test
    @DisplayName("pages follow each other without repeating while gyms are added")
    void pagesDoNotRepeat() throws Exception {
        for (int i = 0; i < 5; i++) {
            gym("Gym " + i, "ACTIVE");
        }
        // Two created at the same instant fall on either side of a page's end.
        owner("UPDATE tenants SET created_at = now() - interval '1 hour' WHERE name IN ('Gym 2 " + mark
                + "', 'Gym 3 " + mark + "')");

        List<String> seen = new ArrayList<>();
        String cursor = "null";
        int pages = 0;
        do {
            Answer page = post("/search", "{\"text\":\"" + mark + "\",\"limit\":2,\"cursor\":" + cursor + "}");
            page.body().get("items").forEach(item -> seen.add(item.get("name").asString()));
            cursor = page.body().get("nextCursor").toString();
            pages++;
            gym("Llegó después", "ACTIVE");
        } while (!"null".equals(cursor));

        assertThat(pages).isEqualTo(3);
        assertThat(seen).hasSize(5).doesNotHaveDuplicates().allMatch(name -> name.startsWith("Gym "));
    }

    @Test
    @DisplayName("what is not a search is refused")
    void invalidSearches() throws Exception {
        String tooMany = IntStream.range(0, 5001).mapToObj(i -> "\"" + new UUID(1, i) + "\"")
                .collect(java.util.stream.Collectors.joining(",", "{\"tenantIds\":[", "]}"));
        for (String body : List.of("{\"text\":\" \"}", "{\"text\":\"" + "a".repeat(121) + "\"}",
                "{\"status\":\"CLOSED\"}", "{\"tenantIds\":[\"x\"]}", "{\"tenantIds\":[null]}",
                "{\"limit\":0}", "{\"limit\":201}", "{\"cursor\":\"x\"}", "no", tooMany)) {
            assertThat(post("/search", body).status()).as(body.substring(0, Math.min(60, body.length())))
                    .isEqualTo(400);
        }
        assertThat(post("/search", tooMany.replaceFirst("\"[^\"]+\",", "").replaceFirst("^", "")).status())
                .as("5,000 are not too many").isEqualTo(200);
    }

    @Test
    @DisplayName("a gym's detail carries its settings and every suspension it has had")
    void detailTellsItsHistory() throws Exception {
        UUID gym = gym("Detalle", "ACTIVE");
        assertThat(detail(gym).body().get("currency").isNull())
                .as("no settings yet, and none of another gym's").isTrue();
        owner("INSERT INTO configurations (id, tenant_id, currency, timezone, enrollment_fee, branding, preferences,"
                + " created_at, updated_at) VALUES (gen_random_uuid(), '" + gym
                + "', 'COP', 'America/Bogota', 0, '{}', '{}', now(), now())");
        owner("UPDATE tenants SET email = 'hola@detalle.test', phone = '+57 1' WHERE id = '" + gym + "'");

        post("/" + gym + "/suspend", "{\"reason\":\"  No contesta  \"}");
        post("/" + gym + "/reactivate", null);
        post("/" + gym + "/suspend", "{\"reason\":\"Otra vez\"}");

        JsonNode body = detail(gym).body();
        assertThat(body.get("email").asString()).isEqualTo("hola@detalle.test");
        assertThat(body.get("phone").asString()).isEqualTo("+57 1");
        assertThat(body.get("currency").asString()).isEqualTo("COP");
        assertThat(body.get("timezone").asString()).isEqualTo("America/Bogota");
        assertThat(body.get("createdAt").asString()).isNotBlank();
        assertThat(body.get("openCauses").toString()).isEqualTo("[\"OPERATOR\"]");

        JsonNode suspensions = body.get("suspensions");
        assertThat(suspensions).hasSize(2);
        assertThat(suspensions.get(0).get("reason").asString()).as("newest first").isEqualTo("Otra vez");
        assertThat(suspensions.get(0).get("closedAt").isNull()).isTrue();
        assertThat(suspensions.get(1).get("reason").asString()).as("trimmed").isEqualTo("No contesta");
        assertThat(suspensions.get(1).get("openedBy").asString()).isEqualTo(operator.toString());
        assertThat(suspensions.get(1).get("closedBy").asString()).isEqualTo(operator.toString());

        assertThat(detail(UUID.randomUUID()).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("suspending needs a reason, and nothing is repeated in silence")
    void suspendAndLift() throws Exception {
        UUID gym = gym("Suspendible", "ACTIVE");
        for (String body : new String[] {null, "{}", "{\"reason\":\"  a  \"}", "{\"reason\":\"" + "a".repeat(501) + "\"}"}) {
            assertThat(post("/" + gym + "/suspend", body).status()).isEqualTo(400);
        }
        assertThat(post("/" + gym + "/reactivate", null).body().get("type").asString()).endsWith("/not-suspended");

        Answer suspended = post("/" + gym + "/suspend", "{\"reason\":\"No contesta\"}");
        assertThat(suspended.status()).isEqualTo(200);
        assertThat(suspended.body().get("status").asString()).isEqualTo("SUSPENDED");

        Answer again = post("/" + gym + "/suspend", "{\"reason\":\"Otra razón\"}");
        assertThat(again.status()).isEqualTo(409);
        assertThat(again.body().get("type").asString()).endsWith("/already-suspended");
        assertThat(detail(gym).body().get("suspensions")).hasSize(1);

        Answer lifted = post("/" + gym + "/reactivate", null);
        assertThat(lifted.body().get("status").asString()).isEqualTo("ACTIVE");
        assertThat(post("/" + gym + "/reactivate", null).status()).isEqualTo(409);

        Answer settingUp = post("/" + gym("Naciendo", "PROVISIONING") + "/suspend", "{\"reason\":\"Pronto\"}");
        assertThat(settingUp.status()).isEqualTo(409);
        assertThat(settingUp.body().get("type").asString()).endsWith("/not-suspendable");
        assertThat(post("/" + UUID.randomUUID() + "/suspend", "{\"reason\":\"Nadie\"}").status()).isEqualTo(404);
    }

    @Test
    @DisplayName("lifting Virtue's suspension leaves the subscription's in force")
    void theSubscriptionsSuspensionStays() throws Exception {
        UUID gym = gym("Dos causas", "SUSPENDED");
        owner("INSERT INTO tenant_suspensions (id, tenant_id, cause, opened_at) VALUES (gen_random_uuid(), '"
                + gym + "', 'SUBSCRIPTION', now())");
        assertThat(post("/" + gym + "/reactivate", null).status())
                .as("Virtue has none open").isEqualTo(409);

        post("/" + gym + "/suspend", "{\"reason\":\"Además\"}");
        Answer lifted = post("/" + gym + "/reactivate", null);

        assertThat(lifted.status()).isEqualTo(200);
        assertThat(lifted.body().get("status").asString()).isEqualTo("SUSPENDED");
        assertThat(lifted.body().get("openCauses").toString()).isEqualTo("[\"SUBSCRIPTION\"]");
        assertThat(events(gym)).as("nobody saw a change").isEmpty();
    }

    @Test
    @DisplayName("two operators suspending at once leave one suspension")
    void atOnce() throws Exception {
        for (int round = 0; round < 10; round++) {
            UUID gym = gym("Carrera " + round, "ACTIVE");
            List<Integer> statuses = IntStream.range(0, 4).parallel().mapToObj(i -> {
                try {
                    return post("/" + gym + "/suspend", "{\"reason\":\"A la vez\"}").status();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }).sorted().toList();
            assertThat(statuses).containsExactly(200, 409, 409, 409);
        }
    }

    @Test
    @DisplayName("the gym's trail says Virtue did it, and neither who nor why")
    void eventsNameVirtueOnly() throws Exception {
        UUID gym = gym("Rastro", "ACTIVE");
        post("/" + gym + "/suspend", "{\"reason\":\"Motivo reservado\"}");
        post("/" + gym + "/reactivate", null);

        assertThat(events(gym)).extracting(e -> e.get("eventType").asString())
                .containsExactly("organization.tenant.suspended", "organization.tenant.reactivated");
        assertThat(events(gym)).allSatisfy(event -> {
            assertThat(event.get("actorType").asString()).isEqualTo("VIRTUE");
            assertThat(event.get("actorStaffId").isNull()).isTrue();
            assertThat(event.toString()).doesNotContain("Motivo reservado").doesNotContain(operator.toString());
        });
    }
}
