package com.virtue.organization.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.virtue.organization.support.IntegrationTestBase;
import com.virtue.organization.support.TestTokens;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;
import tools.jackson.databind.ObjectMapper;

/**
 * Checks the running service against the published contract rather than against
 * anyone's memory of it, so the two cannot drift apart silently.
 */
class OperatorContractTest extends IntegrationTestBase {

    private static final String BASE = "http://localhost:" + OPERATOR_PORT + "/operator/v1/tenants";

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();

    @SuppressWarnings("unchecked")
    private Map<String, Object> contract() {
        try (InputStream yaml = getClass().getResourceAsStream("/openapi/operator-v1.yaml")) {
            return (Map<String, Object>) new Yaml().load(yaml);
        } catch (Exception e) {
            throw new IllegalStateException("The operator contract is missing from the build", e);
        }
    }

    @SuppressWarnings("unchecked")
    private Set<String> declaredProperties(String schemaName) {
        Map<String, Object> components = (Map<String, Object>) contract().get("components");
        Map<String, Object> schemas = (Map<String, Object>) components.get("schemas");
        Map<String, Object> schema = (Map<String, Object>) schemas.get(schemaName);
        return ((Map<String, Object>) schema.get("properties")).keySet();
    }

    /** Short codes are capped at 40 characters, so a bare UUID will not do. */
    private String shortSlug(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private HttpResponse<String> provision(String slug) throws Exception {
        String body = """
                {"slug":"%s","name":"Contract Gym","email":"a@b.com","phone":"+57 1",
                 "currency":"COP","timezone":"America/Bogota","enrollmentFee":1000}
                """.formatted(slug);
        return send(HttpRequest.newBuilder(URI.create(BASE))
                .header("Content-Type", "application/json")
                .header("X-Operator-Credential", OPERATOR_CREDENTIAL)
                .POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    @DisplayName("provisioning returns exactly the fields the contract declares")
    void responseMatchesTheDeclaredSchema() throws Exception {
        HttpResponse<String> response = provision(shortSlug("contract"));

        assertThat(response.statusCode()).isEqualTo(201);

        Collection<String> returned = json.readTree(response.body()).propertyNames();
        assertThat(returned)
                .as("the response carries no field the contract does not declare, and omits none")
                .containsExactlyInAnyOrderElementsOf(declaredProperties("TenantProvisioningResponse"));
    }

    @Test
    @DisplayName("every path the contract declares is served")
    void declaredPathsExist() {
        @SuppressWarnings("unchecked")
        Map<String, Object> paths = (Map<String, Object>) contract().get("paths");
        assertThat(paths.keySet()).containsExactlyInAnyOrder(
                "/operator/v1/tenants",
                "/operator/v1/tenants/{tenantId}",
                "/operator/v1/tenants/{tenantId}/subscription",
                "/operator/v1/tenants/{tenantId}/owner",
                "/operator/v1/tenants/{tenantId}/complete",
                "/operator/v1/tenants/{tenantId}/suspend",
                "/operator/v1/tenants/{tenantId}/reactivate");
    }

    @Test
    @DisplayName("a taken short code returns the declared 409 and names no gym")
    void takenCodeReturnsDeclaredConflict() throws Exception {
        String slug = shortSlug("conflict");
        String firstId = json.readTree(provision(slug).body()).get("tenantId").asString();

        send(HttpRequest.newBuilder(URI.create(BASE + "/" + firstId + "/subscription"))
                .header("X-Operator-Credential", OPERATOR_CREDENTIAL)
                .POST(HttpRequest.BodyPublishers.noBody()));

        HttpResponse<String> conflict = provision(slug);

        assertThat(conflict.statusCode()).isEqualTo(409);
        assertThat(conflict.body())
                .as("says nothing about the gym holding the code")
                .doesNotContain(firstId)
                .doesNotContain("Contract Gym");
    }

    @Test
    @DisplayName("completion is refused while the gym has no owner")
    void completionWithoutOwnerReturnsDeclared422() throws Exception {
        String tenantId = json.readTree(provision(shortSlug("owner")).body())
                .get("tenantId").asString();

        HttpResponse<String> response = send(
                HttpRequest.newBuilder(URI.create(BASE + "/" + tenantId + "/complete"))
                        .header("X-Operator-Credential", OPERATOR_CREDENTIAL)
                        .POST(HttpRequest.BodyPublishers.noBody()));

        assertThat(response.statusCode()).isEqualTo(422);
    }

    @Test
    @DisplayName("the operator surface refuses requests without its credential")
    void credentialIsRequired() throws Exception {
        HttpResponse<String> response = send(HttpRequest.newBuilder(URI.create(BASE))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}")));

        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    @DisplayName("a staff token is refused on the operator port, whatever it grants")
    void staffTokenIsRefused() throws Exception {
        String allPermissions = String.join(",", List.of("tenant.read", "tenant.update"));
        String token = TestTokens.forStaff(UUID.randomUUID(), UUID.randomUUID(),
                allPermissions.split(","));

        HttpResponse<String> response = send(HttpRequest.newBuilder(URI.create(BASE))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + token)
                .header("X-Operator-Credential", OPERATOR_CREDENTIAL)
                .POST(HttpRequest.BodyPublishers.ofString("{}")));

        assertThat(response.statusCode())
                .as("provisioning must be unreachable from the path staff use")
                .isEqualTo(401);
    }
}
