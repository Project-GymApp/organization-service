package com.virtue.organization.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.virtue.organization.support.IntegrationTestBase;
import com.virtue.organization.support.TestTokens;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * Every operator route that changes a gym leaves one record naming who did it (015 FR-032, SC-006), and no
 * operator answer carries data of a gym's people or money (FR-035, SC-007). The routes and the fields come
 * from the document, so a new one fails here until it is accounted for.
 */
@SuppressWarnings("unchecked")
class OperatorActionsTest extends IntegrationTestBase {

    private static final String BASE = "/operator/v1/tenants";

    /** The server's shared credential alone, which names no one. */
    private static final Set<String> SERVER_ONLY =
            Set.of("post " + BASE, "put " + BASE + "/{tenantId}/owner", "post " + BASE + "/{tenantId}/complete");
    private static final Set<String> ONLY_ASKS = Set.of("post " + BASE + "/search");
    private static final Set<String> CHANGES =
            Set.of("post " + BASE + "/{tenantId}/suspend", "post " + BASE + "/{tenantId}/reactivate");

    private final HttpClient http = HttpClient.newHttpClient();
    private final Map<String, Object> contract = read();

    private Map<String, Object> read() {
        try (InputStream yaml = getClass().getResourceAsStream("/openapi/operator-v1.yaml")) {
            return new Yaml().load(yaml);
        } catch (Exception e) {
            throw new IllegalStateException("The operator contract is missing from the build", e);
        }
    }

    private Map<String, Map<String, Object>> paths() {
        return (Map<String, Map<String, Object>>) contract.get("paths");
    }

    @Test
    @DisplayName("every documented route that is not a plain read is accounted for")
    void everyRouteIsKnown() {
        Set<String> documented = new TreeSet<>();
        paths().forEach((path, item) -> List.of("post", "put", "patch", "delete").stream()
                .filter(item::containsKey).forEach(method -> documented.add(method + " " + path)));

        Set<String> known = new TreeSet<>(CHANGES);
        known.addAll(ONLY_ASKS);
        known.addAll(SERVER_ONLY);
        assertThat(documented).isEqualTo(known);
    }

    @Test
    @DisplayName("suspending and lifting leave one record each, with who and why")
    void changesAreRecorded() throws Exception {
        UUID gym = UUID.randomUUID();
        try (var owner = ownerConnection(); var statement = owner.createStatement()) {
            statement.execute("""
                    INSERT INTO tenants (id, slug, name, status, provisioning_state, owner_user_id, created_at, updated_at)
                    VALUES ('%s', 'g-%s', 'Recorded', 'ACTIVE', 'COMPLETE', '%s', now(), now())"""
                    .formatted(gym, gym.toString().substring(0, 13), UUID.randomUUID()));
        }
        UUID opened = UUID.randomUUID();
        UUID closed = UUID.randomUUID();
        assertThat(post(gym + "/suspend", opened, "{\"reason\":\"Falta de respuesta\"}")).isEqualTo(200);
        assertThat(post(gym + "/reactivate", closed, null)).isEqualTo(200);

        try (var owner = ownerConnection(); var statement = owner.createStatement();
                var rows = statement.executeQuery("SELECT * FROM tenant_suspensions WHERE tenant_id = '" + gym + "'")) {
            assertThat(rows.next()).isTrue();
            assertThat(rows.getObject("opened_by_operator_id")).isEqualTo(opened);
            assertThat(rows.getObject("closed_by_operator_id")).isEqualTo(closed);
            assertThat(rows.getString("reason")).isEqualTo("Falta de respuesta");
            assertThat(rows.next()).isFalse();
        }
    }

    private int post(String path, UUID operator, String body) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + OPERATOR_PORT + BASE + "/" + path))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + TestTokens.forOperator(operator))
                .POST(body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body))
                .build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    @Test
    @DisplayName("no answer has a field about clients, staff, sales or payments")
    void noPersonalData() {
        Set<String> fields = new TreeSet<>();
        paths().values().forEach(item -> item.values().stream().filter(Map.class::isInstance)
                .map(operation -> (Map<String, Object>) ((Map<String, Object>) operation).get("responses"))
                .filter(java.util.Objects::nonNull)
                .forEach(responses -> responses.forEach((status, answer) -> {
                    if (String.valueOf(status).startsWith("2")) {
                        collect(answer, fields);
                    }
                })));

        Pattern about = Pattern.compile(
                "client|member|staff|person|sale|payment|charge|invoice|cash|document|birth|phone|email|address",
                Pattern.CASE_INSENSITIVE);
        assertThat(fields).contains("slug", "suspensions");
        assertThat(fields.stream().filter(field -> about.matcher(field).find()))
                .as("the gym's own contact, and nothing of its people")
                .containsExactlyInAnyOrder("email", "phone");
    }

    /** The name of every field under a node, following references. No schema here refers to itself. */
    private void collect(Object node, Set<String> fields) {
        if (node instanceof List<?> list) {
            list.forEach(part -> collect(part, fields));
        } else if (node instanceof Map<?, ?> map) {
            if (map.get("$ref") instanceof String ref) {
                Object target = contract;
                for (String step : ref.substring(2).split("/")) {
                    target = ((Map<String, Object>) target).get(step);
                }
                collect(target, fields);
            }
            if (map.get("properties") instanceof Map<?, ?> properties) {
                properties.keySet().forEach(name -> fields.add((String) name));
            }
            map.values().forEach(value -> collect(value, fields));
        }
    }
}
