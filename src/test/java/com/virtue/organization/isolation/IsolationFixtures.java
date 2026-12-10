package com.virtue.organization.isolation;

import com.virtue.organization.support.IntegrationTestBase;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

/** Two-tenant seed data shared by the isolation tests. */
final class IsolationFixtures {

    static final UUID TENANT_A = UUID.fromString("aaaaaaaa-1111-1111-1111-111111111111");
    static final UUID TENANT_B = UUID.fromString("bbbbbbbb-2222-2222-2222-222222222222");

    private IsolationFixtures() {
    }

    /**
     * Seeded as the owner, because the policies would refuse the rows the tests
     * need.
     *
     * <p>Idempotent: several test classes seed the same two gyms into one shared
     * database, and each runs in its own Spring context. A strict insert would
     * make the second class to run fail on the unique index rather than on
     * anything it was testing.
     */
    static void seed(Connection owner) throws SQLException {
        tenant(owner, TENANT_A, "gym-a");
        tenant(owner, TENANT_B, "gym-b");
        // The same branch name in both gyms: per-tenant uniqueness, not global.
        branchIfAbsent(owner, TENANT_A, "Sede Norte");
        branchIfAbsent(owner, TENANT_B, "Sede Norte");
    }

    /** The gym's branch of this name, created if it does not exist yet. */
    static UUID branchIfAbsent(Connection connection, UUID tenantId, String name)
            throws SQLException {
        try (PreparedStatement s = connection.prepareStatement(
                "SELECT id FROM branches WHERE tenant_id = ? AND lower(name) = lower(?)")) {
            s.setObject(1, tenantId);
            s.setString(2, name);
            try (java.sql.ResultSet rs = s.executeQuery()) {
                if (rs.next()) {
                    return rs.getObject(1, UUID.class);
                }
            }
        }
        return branch(connection, tenantId, name);
    }

    static void tenant(Connection connection, UUID id, String slug) throws SQLException {
        try (PreparedStatement s = connection.prepareStatement(
                "INSERT INTO tenants (id, slug, name, status, provisioning_state, created_at, updated_at) "
                        + "VALUES (?, ?, ?, 'ACTIVE', 'TENANT_CREATED', ?, ?) ON CONFLICT DO NOTHING")) {
            s.setObject(1, id);
            s.setString(2, slug);
            s.setString(3, slug);
            s.setObject(4, now());
            s.setObject(5, now());
            s.executeUpdate();
        }
    }

    /** The gym's one configuration, created if it does not exist yet. */
    static void configurationIfAbsent(Connection connection, UUID tenantId) throws SQLException {
        try (PreparedStatement s = connection.prepareStatement(
                "INSERT INTO configurations (id, tenant_id, currency, timezone, enrollment_fee, "
                        + "created_at, updated_at) VALUES (?, ?, 'COP', 'America/Bogota', 0, ?, ?) "
                        + "ON CONFLICT (tenant_id) DO NOTHING")) {
            s.setObject(1, UUID.randomUUID());
            s.setObject(2, tenantId);
            s.setObject(3, now());
            s.setObject(4, now());
            s.executeUpdate();
        }
    }

    static UUID branch(Connection connection, UUID tenantId, String name) throws SQLException {
        UUID id = UUID.randomUUID();
        try (PreparedStatement s = connection.prepareStatement(
                "INSERT INTO branches (id, tenant_id, name, status, created_at, updated_at) "
                        + "VALUES (?, ?, ?, 'ACTIVE', ?, ?)")) {
            s.setObject(1, id);
            s.setObject(2, tenantId);
            s.setString(3, name);
            s.setObject(4, now());
            s.setObject(5, now());
            s.executeUpdate();
        }
        return id;
    }

    static void setTenant(Connection connection, UUID tenantId) throws SQLException {
        try (PreparedStatement s =
                connection.prepareStatement("SELECT set_config('virtue.tenant_id', ?, false)")) {
            s.setString(1, tenantId.toString());
            s.execute();
        }
    }

    static java.time.OffsetDateTime now() {
        return Instant.now().atOffset(ZoneOffset.UTC);
    }

    static Connection owner() throws SQLException {
        return IntegrationTestBase.ownerConnection();
    }

    static Connection app() throws SQLException {
        return IntegrationTestBase.appConnection();
    }
}
