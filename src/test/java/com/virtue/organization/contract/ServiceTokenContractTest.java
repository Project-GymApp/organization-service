package com.virtue.organization.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.virtue.organization.security.InternalTenantHeaderFilter;
import com.virtue.organization.support.IntegrationTestBase;
import com.virtue.organization.support.TestTokens;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 001 contract C21, "Contract tests": C7, C7a and C18 answer only a service token
 * for this service carrying that contract's scope; no service token stands in for
 * a staff session (spec FR-090, FR-092). C23 (009) likewise.
 */
class ServiceTokenContractTest extends IntegrationTestBase {

    private static final UUID TENANT = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    record Contract(String name, String path, String scope, String otherScope, int answer) {

        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Contract> contracts() {
        return Stream.of(
                new Contract("C7", "/internal/v1/tenants/" + TENANT + "/status",
                        "organization:tenant-status", "organization:tenant-identity", 404),
                new Contract("C7a", "/internal/v1/tenants/by-slug/no-such-gym",
                        "organization:tenant-by-slug", "organization:tenant-status", 404),
                new Contract("C18", "/internal/v1/tenants/" + TENANT + "/identity",
                        "organization:tenant-identity", "organization:tenant-by-slug", 404),
                // C23 (009): an unknown gym simply has no branches.
                new Contract("C23", "/internal/v1/branches",
                        "organization:branches-list", "organization:tenant-identity", 200));
    }

    private int status(String path, String token) throws Exception {
        // Harmless on C7, C7a and C18, which name their tenant in the path.
        var request = get(path).header(InternalTenantHeaderFilter.TENANT_HEADER, TENANT.toString());
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mockMvc.perform(request).andReturn().getResponse().getStatus();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("contracts")
    @DisplayName("no token, a staff session, another audience's token or an expired one is 401")
    void unauthenticated(Contract contract) throws Exception {
        assertThat(status(contract.path(), null)).as("no token").isEqualTo(401);
        assertThat(status(contract.path(), TestTokens.forStaff(TENANT, UUID.randomUUID())))
                .as("staff session").isEqualTo(401);
        assertThat(status(contract.path(),
                TestTokens.forService("people", 300, contract.scope())))
                .as("token for another service").isEqualTo(401);
        assertThat(status(contract.path(),
                TestTokens.forService("organization", -120, contract.scope())))
                .as("expired token").isEqualTo(401);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("contracts")
    @DisplayName("a token without the contract's scope is 403; with it, the contract answers")
    void scoped(Contract contract) throws Exception {
        assertThat(status(contract.path(),
                TestTokens.forService("organization", 300, contract.otherScope())))
                .as("missing scope").isEqualTo(403);
        // Unknown gym: the contract's own answer, not a refusal.
        assertThat(status(contract.path(),
                TestTokens.forService("organization", 300, contract.scope())))
                .as("right token").isEqualTo(contract.answer());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/internal/v1/branches/00000000-0000-0000-0000-000000000001",
            "/internal/v1/configuration", "/api/v1/branches"})
    @DisplayName("a service token is not a staff session on C5, C6 or the tenant API")
    void serviceTokenIsNotASession(String path) throws Exception {
        assertThat(status(path, TestTokens.forService("organization", 300, TestTokens.ALL_SCOPES)))
                .isEqualTo(401);
    }
}
