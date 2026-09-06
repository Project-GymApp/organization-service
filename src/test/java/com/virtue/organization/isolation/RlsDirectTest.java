package com.virtue.organization.isolation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.virtue.organization.support.IntegrationTestBase;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Proves the isolation mechanism is the <em>database</em>, not the application.
 *
 * <p>Every query here is issued over a raw JDBC connection as the restricted
 * application role, bypassing Spring, the repositories and the tenant-scoped
 * datasource entirely. If isolation depended on application code, these tests
 * would return data. They must return nothing.
 *
 * <p>This is spec SC-002, and the single most important test in the repository:
 * every later Virtue service copies this mechanism, so a failure here would
 * propagate to all of them.
 */
class RlsDirectTest extends IntegrationTestBase {

    private static final UUID TENANT_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID TENANT_B = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @BeforeAll
    static void seedTwoTenants() throws SQLException {
        // Seeded as the owner, because the policies would otherwise refuse the
        // very rows the test needs.
        try (Connection connection = ownerConnection()) {
            insertTenant(connection, TENANT_A, "gyma", "Gym A");
            insertTenant(connection, TENANT_B, "gymb", "Gym B");
            insertBranch(connection, TENANT_A, "Sede Norte");
            insertBranch(connection, TENANT_B, "Sede Norte");
        }
    }

    @Test
    @DisplayName("no tenant set: reads return nothing, not everything")
    void readsWithoutTenantReturnNothing() throws SQLException {
        try (Connection connection = appConnection();
                Statement statement = connection.createStatement();
                ResultSet rs = statement.executeQuery("SELECT count(*) FROM branches")) {
            rs.next();
            // Fails closed. An empty result is safe; the whole table is not.
            assertThat(rs.getInt(1)).isZero();
        }
    }

    @Test
    @DisplayName("tenant set: reads return only that tenant's rows")
    void readsWithTenantReturnOnlyThatTenant() throws SQLException {
        try (Connection connection = appConnection()) {
            setTenant(connection, TENANT_A);
            try (Statement statement = connection.createStatement();
                    ResultSet rs = statement.executeQuery(
                            "SELECT tenant_id FROM branches")) {
                int rows = 0;
                while (rs.next()) {
                    assertThat(UUID.fromString(rs.getString(1))).isEqualTo(TENANT_A);
                    rows++;
                }
                assertThat(rows).isOne();
            }
        }
    }

    @Test
    @DisplayName("configuration is scoped the same way")
    void configurationIsAlsoScoped() throws SQLException {
        try (Connection connection = ownerConnection()) {
            insertConfiguration(connection, TENANT_A);
            insertConfiguration(connection, TENANT_B);
        }
        try (Connection connection = appConnection();
                Statement statement = connection.createStatement();
                ResultSet rs = statement.executeQuery("SELECT count(*) FROM configurations")) {
            rs.next();
            assertThat(rs.getInt(1)).isZero();
        }
    }

    @Test
    @DisplayName("a malformed tenant setting does not open the table")
    void malformedTenantSettingDoesNotOpenTheTable() throws SQLException {
        try (Connection connection = appConnection()) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("BEGIN");
                statement.execute("SELECT set_config('virtue.tenant_id', 'not-a-uuid', true)");
            }
            // A blank setting is tolerated and means "no tenant" (V6), but a
            // genuinely malformed value must still fail the query rather than
            // degrade into matching everything.
            assertThatThrownBy(() -> {
                try (Statement statement = connection.createStatement()) {
                    statement.executeQuery("SELECT count(*) FROM branches");
                }
            }).isInstanceOf(SQLException.class);
        }
    }

    private static void setTenant(Connection connection, UUID tenantId) throws SQLException {
        try (PreparedStatement statement =
                connection.prepareStatement("SELECT set_config('virtue.tenant_id', ?, false)")) {
            statement.setString(1, tenantId.toString());
            statement.execute();
        }
    }

    private static void insertTenant(Connection connection, UUID id, String slug, String name)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO tenants (id, slug, name, status, provisioning_state, created_at, updated_at) "
                        + "VALUES (?, ?, ?, 'ACTIVE', 'TENANT_CREATED', ?, ?)")) {
            statement.setObject(1, id);
            statement.setString(2, slug);
            statement.setString(3, name);
            statement.setObject(4, Instant.now().atOffset(java.time.ZoneOffset.UTC));
            statement.setObject(5, Instant.now().atOffset(java.time.ZoneOffset.UTC));
            statement.executeUpdate();
        }
    }

    private static void insertBranch(Connection connection, UUID tenantId, String name)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO branches (id, tenant_id, name, status, created_at, updated_at) "
                        + "VALUES (?, ?, ?, 'ACTIVE', ?, ?)")) {
            statement.setObject(1, UUID.randomUUID());
            statement.setObject(2, tenantId);
            statement.setString(3, name);
            statement.setObject(4, Instant.now().atOffset(java.time.ZoneOffset.UTC));
            statement.setObject(5, Instant.now().atOffset(java.time.ZoneOffset.UTC));
            statement.executeUpdate();
        }
    }

    private static void insertConfiguration(Connection connection, UUID tenantId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO configurations (id, tenant_id, currency, timezone, enrollment_fee, "
                        + "created_at, updated_at) VALUES (?, ?, 'COP', 'America/Bogota', 0, ?, ?) "
                        + "ON CONFLICT (tenant_id) DO NOTHING")) {
            statement.setObject(1, UUID.randomUUID());
            statement.setObject(2, tenantId);
            statement.setObject(3, Instant.now().atOffset(java.time.ZoneOffset.UTC));
            statement.setObject(4, Instant.now().atOffset(java.time.ZoneOffset.UTC));
            statement.executeUpdate();
        }
    }
}
