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

/**
 * Base for tests that need a real database.
 *
 * <p>PostgreSQL, never H2 or any in-memory substitute: row-level security
 * policies cannot exist in one, so the property this service is built to
 * guarantee would silently go untested.
 *
 * <h2>Two identities, exactly as in production</h2>
 * Flyway connects as the owner and creates the tables, the policies and the
 * restricted role. The application connects as that restricted role. Testing as
 * the owner would bypass the very thing under test.
 *
 * <h2>Where the database comes from</h2>
 * Testcontainers by default. If {@code TEST_DB_URL} is set, that database is used
 * instead and no container is started.
 *
 * <p>The escape hatch exists because Testcontainers cannot negotiate with every
 * Docker distribution — Docker Desktop 29 on Windows proxies its named pipes in a
 * way its client rejects. Rather than leave the isolation suite unrunnable on
 * such a machine, the tests accept a database someone else started. What is under
 * test is PostgreSQL's behaviour, not Testcontainers'.
 *
 * <h2>One context for every test</h2>
 * MockMvc is configured here rather than per class so that all tests share a
 * single cached context. Two contexts would both try to bind the operator port,
 * and the second would fail to start.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@org.springframework.context.annotation.Import(Stubs.class)
public abstract class IntegrationTestBase {

    public static final String APP_ROLE = "virtue_organization_app";
    public static final String APP_PASSWORD = "test_app_password";

    /** Fixed rather than random: the operator chain is matched on the local port. */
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
        // Flyway: the owner, which creates the tables, the policies and the app role.
        registry.add("spring.flyway.url", IntegrationTestBase::jdbcUrl);
        registry.add("spring.flyway.user", IntegrationTestBase::ownerUser);
        registry.add("spring.flyway.password", IntegrationTestBase::ownerPassword);
        registry.add("spring.flyway.placeholders.appRole", () -> APP_ROLE);
        registry.add("spring.flyway.placeholders.appPassword", () -> APP_PASSWORD);

        // The application: the restricted role, so the policies actually apply.
        registry.add("spring.datasource.url", IntegrationTestBase::jdbcUrl);
        registry.add("spring.datasource.username", () -> APP_ROLE);
        registry.add("spring.datasource.password", () -> APP_PASSWORD);

        // Verify tokens against the test key pair; Auth (004) supplies the real one.
        registry.add("virtue.security.jwt.public-key", TestTokens::publicKeyBase64);
        // Tests sign their own tokens; the JWKS default would point at a running Auth.
        registry.add("virtue.security.jwt.jwks-uri", () -> "");

        registry.add("virtue.operator.port", () -> String.valueOf(OPERATOR_PORT));
        registry.add("management.server.port", () -> String.valueOf(MANAGEMENT_PORT));
    }

    /** Moves a gym past its first step, as the removed operator "subscription" step used to. */
    public static void advance(java.util.UUID tenantId) {
        try (Connection c = ownerConnection(); var st = c.prepareStatement(
                "UPDATE tenants SET provisioning_state = 'OWNER_ASSIGNED', owner_user_id = gen_random_uuid() WHERE id = ?")) {
            st.setObject(1, tenantId);
            st.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A connection as the restricted application role, for direct-datastore tests. */
    public static Connection appConnection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl(), APP_ROLE, APP_PASSWORD);
    }

    /** A connection as the owner, to seed rows the policies would otherwise block. */
    public static Connection ownerConnection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl(), ownerUser(), ownerPassword());
    }
}
