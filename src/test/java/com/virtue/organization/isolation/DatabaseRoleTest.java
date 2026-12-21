package com.virtue.organization.isolation;

import static org.assertj.core.api.Assertions.assertThat;

import com.virtue.organization.support.IntegrationTestBase;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Row-level security is only unbypassable while the application's role stays
 * powerless. Granting it {@code BYPASSRLS} would remove every isolation
 * guarantee in the service and break no functional test whatsoever.
 *
 * <p>This test is the guard against that, and against a well-meaning grant of
 * DELETE on business data.
 */
class DatabaseRoleTest extends IntegrationTestBase {

    @Test
    @DisplayName("the application role cannot bypass the policies")
    void applicationRoleIsPowerless() throws SQLException {
        try (Connection connection = ownerConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "SELECT rolsuper, rolbypassrls, rolcreaterole, rolcreatedb "
                                + "FROM pg_roles WHERE rolname = ?")) {
            statement.setString(1, APP_ROLE);
            try (ResultSet rs = statement.executeQuery()) {
                assertThat(rs.next()).as("the application role must exist").isTrue();
                assertThat(rs.getBoolean("rolsuper"))
                        .as("a superuser bypasses every policy").isFalse();
                assertThat(rs.getBoolean("rolbypassrls"))
                        .as("BYPASSRLS silently removes all tenant isolation").isFalse();
                assertThat(rs.getBoolean("rolcreaterole")).isFalse();
                assertThat(rs.getBoolean("rolcreatedb")).isFalse();
            }
        }
    }

    @Test
    @DisplayName("the application role holds no DELETE on business tables")
    void applicationRoleCannotDeleteBusinessData() throws SQLException {
        for (String table : new String[] {"tenants", "branches", "configurations"}) {
            assertThat(hasPrivilege(table, "DELETE"))
                    .as("%s must not be deletable: history is archived, never destroyed", table)
                    .isFalse();
        }
    }

    @Test
    @DisplayName("the application role can still do its job")
    void applicationRoleCanReadAndWrite() throws SQLException {
        for (String table : new String[] {"tenants", "branches", "configurations"}) {
            assertThat(hasPrivilege(table, "SELECT")).as("%s must be readable", table).isTrue();
            assertThat(hasPrivilege(table, "INSERT")).as("%s must be writable", table).isTrue();
            assertThat(hasPrivilege(table, "UPDATE")).as("%s must be updatable", table).isTrue();
        }
    }

    @Test
    @DisplayName("the application is not the table owner")
    void applicationRoleDoesNotOwnTheTables() throws SQLException {
        try (Connection connection = ownerConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "SELECT tableowner FROM pg_tables WHERE schemaname = 'public' "
                                + "AND tablename = 'branches'");
                ResultSet rs = statement.executeQuery()) {
            assertThat(rs.next()).isTrue();
            assertThat(rs.getString(1)).isNotEqualTo(APP_ROLE);
        }
    }

    @Test
    @DisplayName("a suspension can be closed, and nothing else about it rewritten")
    void suspensionIsOnlyClosed() throws SQLException {
        assertThat(hasPrivilege("tenant_suspensions", "DELETE")).isFalse();
        for (String column : new String[] {"reason", "opened_by_operator_id", "opened_at", "cause", "tenant_id"}) {
            assertThat(canUpdateSuspension(column)).as("%s is the record", column).isFalse();
        }
        for (String column : new String[] {"closed_at", "closed_by_operator_id"}) {
            assertThat(canUpdateSuspension(column)).as("%s closes it", column).isTrue();
        }
    }

    private boolean canUpdateSuspension(String column) throws SQLException {
        try (Connection connection = ownerConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "SELECT has_column_privilege(?, 'tenant_suspensions', ?, 'UPDATE')")) {
            statement.setString(1, APP_ROLE);
            statement.setString(2, column);
            try (ResultSet rs = statement.executeQuery()) {
                rs.next();
                return rs.getBoolean(1);
            }
        }
    }

    private boolean hasPrivilege(String table, String privilege) throws SQLException {
        try (Connection connection = ownerConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "SELECT has_table_privilege(?, ?, ?)")) {
            statement.setString(1, APP_ROLE);
            statement.setString(2, table);
            statement.setString(3, privilege);
            try (ResultSet rs = statement.executeQuery()) {
                rs.next();
                return rs.getBoolean(1);
            }
        }
    }
}
