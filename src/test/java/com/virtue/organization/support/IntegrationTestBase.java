package com.virtue.organization.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@org.springframework.context.annotation.Import(Stubs.class)
public abstract class IntegrationTestBase {

    public static final String APP_ROLE = "virtue_organization_app";
    public static final String APP_PASSWORD = "test_app_password";

    public static final int OPERATOR_PORT = 19081;
    public static final int MANAGEMENT_PORT = 19181;
    public static final String OPERATOR_CREDENTIAL = "test_operator_credential";

    private static final String EXTERNAL_URL = System.getenv("TEST_DB_URL");
    private static final String EXTERNAL_OWNER =
            System.getenv().getOrDefault("TEST_DB_OWNER", "virtue_organization_owner");
    private static final String EXTERNAL_OWNER_PASSWORD =
            System.getenv().getOrDefault("TEST_DB_OWNER_PASSWORD", "owner_password");

    private static final PostgreSQLContainer<?> POSTGRES;

    static {
        if (EXTERNAL_URL == null) {
            POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine")
                    .withDatabaseName("organization")
                    .withUsername("virtue_organization_owner")
                    .withPassword("owner_password");
            POSTGRES.start();
        } else {
            POSTGRES = null;
        }
    }

    private static String jdbcUrl() {
        return EXTERNAL_URL != null ? EXTERNAL_URL : POSTGRES.getJdbcUrl();
    }

    private static String ownerUser() {
        return EXTERNAL_URL != null ? EXTERNAL_OWNER : POSTGRES.getUsername();
    }

    private static String ownerPassword() {
        return EXTERNAL_URL != null ? EXTERNAL_OWNER_PASSWORD : POSTGRES.getPassword();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.flyway.url", IntegrationTestBase::jdbcUrl);
        registry.add("spring.flyway.user", IntegrationTestBase::ownerUser);
        registry.add("spring.flyway.password", IntegrationTestBase::ownerPassword);
        registry.add("spring.flyway.placeholders.appRole", () -> APP_ROLE);
        registry.add("spring.flyway.placeholders.appPassword", () -> APP_PASSWORD);

        registry.add("spring.datasource.url", IntegrationTestBase::jdbcUrl);
        registry.add("spring.datasource.username", () -> APP_ROLE);
        registry.add("spring.datasource.password", () -> APP_PASSWORD);

        registry.add("virtue.security.jwt.public-key", TestTokens::publicKeyBase64);
        registry.add("virtue.security.jwt.jwks-uri", () -> "");

        registry.add("virtue.operator.port", () -> String.valueOf(OPERATOR_PORT));
        registry.add("management.server.port", () -> String.valueOf(MANAGEMENT_PORT));
    }

    public static void state(java.util.UUID tenantId, String status, String provisioning) {
        try (Connection c = ownerConnection(); var st = c.prepareStatement(
                "UPDATE tenants SET status = ?, provisioning_state = ?, owner_user_id = gen_random_uuid() WHERE id = ?")) {
            st.setString(1, status);
            st.setString(2, provisioning);
            st.setObject(3, tenantId);
            st.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void advance(java.util.UUID tenantId) {
        try (Connection c = ownerConnection(); var st = c.prepareStatement(
                "UPDATE tenants SET provisioning_state = 'OWNER_ASSIGNED', owner_user_id = gen_random_uuid() WHERE id = ?")) {
            st.setObject(1, tenantId);
            st.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Connection appConnection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl(), APP_ROLE, APP_PASSWORD);
    }

    public static Connection ownerConnection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl(), ownerUser(), ownerPassword());
    }
}
