package com.virtue.organization.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.virtue.organization.api.error.ApiException;
import com.virtue.organization.client.ServiceCredentials;
import com.virtue.organization.client.people.PeopleClient;
import com.virtue.organization.client.people.StaffSummary;
import com.virtue.organization.support.TestTokens;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * The C4 call to People carries a service token from Auth (spec FR-091, 001 C21).
 *
 * <p>One stand-in serves both ends and checks each exactly as C21 says: Auth
 * verifies this service's client assertion, People verifies the token Auth
 * issued. Neither trusts anything it was not shown.
 */
class PeopleServiceTokenTest {

    private static final String KID = "k1";

    private static HttpServer server;
    private static String base;
    private static KeyPair key;

    private static final AtomicInteger issued = new AtomicInteger();
    private static final Set<String> seenJti = new HashSet<>();
    private static volatile boolean authRefuses;

    @BeforeAll
    static void start() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(3072);
        key = generator.generateKeyPair();

        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/internal/v1/oauth/token", PeopleServiceTokenTest::token);
        server.createContext("/internal/v1/staff/", PeopleServiceTokenTest::staffActive);
        server.start();
        base = "http://localhost:" + server.getAddress().getPort();
    }

    @AfterAll
    static void stop() {
        server.stop(0);
    }

    @BeforeEach
    void reset() {
        issued.set(0);
        authRefuses = false;
    }

    private static PeopleClient people(String privateKey) throws Exception {
        ServiceCredentials credentials = new ServiceCredentials("organization", KID, privateKey,
                base + "/internal/v1/oauth/token", Duration.ofSeconds(2));
        return new PeopleClient(base, Duration.ofSeconds(2), credentials);
    }

    private static String privateKey() {
        return Base64.getEncoder().encodeToString(key.getPrivate().getEncoded());
    }

    @Test
    @DisplayName("C4 presents a token Auth issued for People, and reuses it across calls")
    void presentsAndReusesAToken() throws Exception {
        PeopleClient people = people(privateKey());
        UUID tenant = UUID.randomUUID();

        StaffSummary first = people.confirmActiveStaff(tenant, UUID.randomUUID()).orElseThrow();
        people.confirmActiveStaff(tenant, UUID.randomUUID()).orElseThrow();

        assertThat(first.active()).isTrue();
        assertThat(issued.get()).as("one token for both calls").isEqualTo(1);
    }

    @Test
    @DisplayName("when Auth refuses this service, the assignment fails closed")
    void authRefusalFailsClosed() throws Exception {
        authRefuses = true;
        PeopleClient people = people(privateKey());

        assertThatThrownBy(() -> people.confirmActiveStaff(UUID.randomUUID(), UUID.randomUUID()))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    @Test
    @DisplayName("with no key configured, the service starts and the call fails closed")
    void noKeyFailsClosed() throws Exception {
        PeopleClient people = people("");

        assertThatThrownBy(() -> people.confirmActiveStaff(UUID.randomUUID(), UUID.randomUUID()))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        assertThat(issued.get()).isZero();
    }

    // --- Auth: C21, "Obtaining a token" ---------------------------------------

    private static void token(HttpExchange exchange) throws IOException {
        Map<String, String> form = form(new String(
                exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        if (authRefuses || !acceptable(form)) {
            reply(exchange, 401, "{\"error\":\"invalid_client\"}");
            return;
        }
        issued.incrementAndGet();
        reply(exchange, 200, "{\"access_token\":\""
                + TestTokens.forService("people", 300, "people:staff-active")
                + "\",\"token_type\":\"Bearer\",\"expires_in\":300,"
                + "\"scope\":\"people:staff-active\"}");
    }

    private static boolean acceptable(Map<String, String> form) {
        try {
            SignedJWT assertion = SignedJWT.parse(form.get("client_assertion"));
            JWTClaimsSet claims = assertion.getJWTClaimsSet();
            long lifetime = claims.getExpirationTime().getTime() - claims.getIssueTime().getTime();
            return "client_credentials".equals(form.get("grant_type"))
                    && "urn:ietf:params:oauth:client-assertion-type:jwt-bearer"
                            .equals(form.get("client_assertion_type"))
                    && "people".equals(form.get("audience"))
                    && "people:staff-active".equals(form.get("scope"))
                    && KID.equals(assertion.getHeader().getKeyID())
                    && assertion.verify(new RSASSAVerifier((RSAPublicKey) key.getPublic()))
                    && "organization".equals(claims.getIssuer())
                    && "organization".equals(claims.getSubject())
                    && claims.getAudience().contains(base + "/internal/v1/oauth/token")
                    && lifetime <= 60_000
                    && claims.getJWTID() != null
                    && seenJti.add(claims.getJWTID());
        } catch (Exception e) {
            return false;
        }
    }

    // --- People: C21, "Verifying it", on C4 --------------------------------------

    private static void staffActive(HttpExchange exchange) throws IOException {
        String authorization = exchange.getRequestHeaders().getFirst("Authorization");
        String tenant = exchange.getRequestHeaders().getFirst("X-Virtue-Tenant-Id");
        if (tenant == null || !validServiceToken(authorization)) {
            reply(exchange, 401, "{}");
            return;
        }
        String path = exchange.getRequestURI().getPath();
        String staffId = path.split("/")[4];
        reply(exchange, 200, "{\"staffId\":\"" + staffId + "\",\"userId\":\""
                + UUID.randomUUID() + "\",\"active\":true}");
    }

    private static boolean validServiceToken(String authorization) {
        try {
            SignedJWT jwt = SignedJWT.parse(authorization.substring("Bearer ".length()));
            JWTClaimsSet claims = jwt.getJWTClaimsSet();
            return jwt.verify(new RSASSAVerifier(TestTokens.publicKey()))
                    && "svc+jwt".equals(jwt.getHeader().getType().getType())
                    && "service".equals(claims.getClaim("token_use"))
                    && claims.getAudience().contains("people")
                    && Arrays.asList(claims.getStringClaim("scope").split(" "))
                            .contains("people:staff-active");
        } catch (Exception e) {
            return false;
        }
    }

    private static Map<String, String> form(String body) {
        Map<String, String> form = new HashMap<>();
        for (String pair : body.split("&")) {
            String[] parts = pair.split("=", 2);
            form.put(URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
                    parts.length > 1 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "");
        }
        return form;
    }

    private static void reply(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
