package com.virtue.organization.isolation;

import static org.assertj.core.api.Assertions.assertThat;

import com.virtue.organization.support.IntegrationTestBase;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Catches the failure this service is most likely to suffer later: someone adds
 * a tenant-scoped table and forgets its policy.
 *
 * <p>The table would work perfectly in every functional test and leak silently in
 * production. This test is the only thing that would notice.
 */
class SchemaAuditTest extends IntegrationTestBase {

    /** Tables holding tenant data. Anything added here must carry a policy. */
    private static final List<String> TENANT_SCOPED = List.of("branches", "configurations");

    /**
     * Deliberately unscoped: tenants and their suspensions are read before any
     * tenant context exists (sign-in, operator work), and the relay drains every
     * tenant's outbox rows.
     */
    private static final List<String> DELIBERATELY_UNSCOPED = List.of("tenants", "tenant_suspensions", "outbox");

    @Test
    @DisplayName("every tenant-scoped table has row-level security enabled AND forced")
    void tenantScopedTablesAreProtected() throws SQLException {
        try (Connection connection = ownerConnection()) {
            for (String table : TENANT_SCOPED) {
                Protection protection = protectionOf(connection, table);
                assertThat(protection.enabled())
                        .as("%s must have row-level security enabled", table).isTrue();
                assertThat(protection.forced())
                        .as("%s must FORCE row-level security, so the owner is bound too", table)
                        .isTrue();
                assertThat(protection.policies())
                        .as("%s must carry a tenant isolation policy", table).isPositive();
            }
        }
    }

    @Test
    @DisplayName("no tenant-scoped table has been added without being listed here")
    void everyTableIsAccountedFor() throws SQLException {
        try (Connection connection = ownerConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "SELECT tablename FROM pg_tables WHERE schemaname = 'public' "
                                + "AND tablename <> 'flyway_schema_history'");
                ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                String table = rs.getString(1);
                assertThat(TENANT_SCOPED.contains(table) || DELIBERATELY_UNSCOPED.contains(table))
                        .as("%s is neither protected nor recorded as deliberately unscoped; "
                                + "add it to one list and justify the choice", table)
                        .isTrue();
            }
        }
    }

    private Protection protectionOf(Connection connection, String table) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT c.relrowsecurity, c.relforcerowsecurity, "
                        + "(SELECT count(*) FROM pg_policy p WHERE p.polrelid = c.oid) "
                        + "FROM pg_class c WHERE c.relname = ?")) {
            statement.setString(1, table);
            try (ResultSet rs = statement.executeQuery()) {
                assertThat(rs.next()).as("%s must exist", table).isTrue();
                return new Protection(rs.getBoolean(1), rs.getBoolean(2), rs.getInt(3));
            }
        }
    }

    private record Protection(boolean enabled, boolean forced, int policies) {
    }
}
