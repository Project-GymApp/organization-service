package com.virtue.organization.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.virtue.organization.support.IntegrationTestBase;
import com.virtue.organization.support.TestTokens;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * A request no operation serves is the caller's mistake, not a failure of this
 * service: an unknown path, a method the path does not accept and an id that is
 * not a UUID each answer with their own 4xx problem, never 500.
 */
class UnroutableRequestTest extends IntegrationTestBase {

    @LocalServerPort
    private int apiPort;

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();

    private HttpResponse<String> api(String method, String path) throws Exception {
        String token = TestTokens.forStaff(UUID.randomUUID(), UUID.randomUUID(), "branches.read");
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + apiPort + path))
                .header("Authorization", "Bearer " + token)
                .method(method, HttpRequest.BodyPublishers.noBody())
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> operator(String method, String path) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + OPERATOR_PORT + path))
                .header("X-Operator-Credential", OPERATOR_CREDENTIAL)
                .method(method, HttpRequest.BodyPublishers.noBody())
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private void assertProblem(HttpResponse<String> response, int status, String type) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        JsonNode body = json.readTree(response.body());
        assertThat(body.path("type").asString()).isEqualTo("https://virtue.app/errors/" + type);
        assertThat(body.path("correlationId").isMissingNode()).isFalse();
    }

    @Test
    @DisplayName("an unmapped path answers 404 on both ports")
    void unmappedPath() throws Exception {
        assertProblem(api("GET", "/api/v1/nothing"), 404, "not-found");
        assertProblem(operator("GET", "/operator/v1/nothing"), 404, "not-found");
    }

    @Test
    @DisplayName("a method the path does not accept answers 405 with Allow on both ports")
    void wrongMethod() throws Exception {
        HttpResponse<String> api = api("DELETE", "/api/v1/branches/" + UUID.randomUUID());
        assertProblem(api, 405, "method-not-allowed");
        assertThat(api.headers().firstValue("Allow")).hasValueSatisfying(
                allow -> assertThat(allow).contains("GET"));

        HttpResponse<String> operator = operator("GET", "/operator/v1/tenants");
        assertProblem(operator, 405, "method-not-allowed");
        assertThat(operator.headers().firstValue("Allow")).hasValueSatisfying(
                allow -> assertThat(allow).contains("POST"));
    }

    @Test
    @DisplayName("a path id that is not a UUID answers 400 on both ports")
    void malformedPathId() throws Exception {
        assertProblem(api("GET", "/api/v1/branches/undefined"), 400, "validation-failed");
        assertProblem(operator("GET", "/operator/v1/tenants/undefined"), 400, "validation-failed");
    }
}
