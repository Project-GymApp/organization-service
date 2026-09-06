package com.virtue.organization.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Base for tests that need a real database.
 *
 * <p>PostgreSQL in a container, not H2 or any in-memory substitute: row-level
 * security policies cannot exist in one, so the property this whole service is
 * built to guarantee would silently go untested.
 *
 * <p>Two identities, exactly as in production. Flyway connects as the container's
 * owner role and creates the tables and policies; the application connects as the
 * restricted role V5 creates, which is not the owner and holds neither BYPASSRLS
 * nor DELETE. Testing as the owner would bypass the very thing under test.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
public abstract class IntegrationTestBase {

    public static final String APP_ROLE = "virtue_organization_app";
    public static final String APP_PASSWORD = "test_app_password";

    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17-alpine")
                    .withDatabaseName("organization")
                    .withUsername("virtue_organization_owner")
                    .withPassword("owner_password");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        // Flyway: the owner, which creates tables, policies and the app role.
        registry.add("spring.flyway.url", POSTGRES::getJdbcUrl);
        registry.add("spring.flyway.user", POSTGRES::getUsername);
        registry.add("spring.flyway.password", POSTGRES::getPassword);
        registry.add("spring.flyway.placeholders.appRole", () -> APP_ROLE);
        registry.add("spring.flyway.placeholders.appPassword", () -> APP_PASSWORD);

        // The application: the restricted role, so the policies actually apply.
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", () -> APP_ROLE);
        registry.add("spring.datasource.password", () -> APP_PASSWORD);

        // Verify tokens against the test key pair; Auth (004) supplies the real one.
        registry.add("virtue.security.jwt.public-key", TestTokens::publicKeyBase64);

        // The operator port must differ from the application's, or the surfaces
        // could not be told apart by port at all.
        registry.add("virtue.operator.port", () -> "0");
    }

    /** A connection as the restricted application role, for direct-datastore tests. */
    public static java.sql.Connection appConnection() throws java.sql.SQLException {
        return java.sql.DriverManager.getConnection(POSTGRES.getJdbcUrl(), APP_ROLE, APP_PASSWORD);
    }

    /** A connection as the owner, to seed rows the policies would otherwise block. */
    public static java.sql.Connection ownerConnection() throws java.sql.SQLException {
        return java.sql.DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
