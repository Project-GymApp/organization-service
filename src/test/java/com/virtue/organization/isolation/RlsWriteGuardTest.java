package com.virtue.organization.isolation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.virtue.organization.support.IntegrationTestBase;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A read-only policy would still let one tenant plant rows in another's data.
 * {@code WITH CHECK} is what closes that, and this proves it.
 */
class RlsWriteGuardTest extends IntegrationTestBase {

    @BeforeAll
    static void seed() throws SQLException {
        try (Connection owner = IsolationFixtures.owner()) {
            IsolationFixtures.seed(owner);
        }
    }

    @Test
    @DisplayName("an insert naming another tenant is rejected by the policy")
    void crossTenantInsertIsRejected() throws SQLException {
        try (Connection connection = IsolationFixtures.app()) {
            IsolationFixtures.setTenant(connection, IsolationFixtures.TENANT_A);
            assertThatThrownBy(() -> IsolationFixtures.branch(
                    connection, IsolationFixtures.TENANT_B, "Planted"))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("row-level security");
        }
    }

    @Test
    @DisplayName("an update cannot move a row into another tenant")
    void crossTenantUpdateIsRejected() throws SQLException {
        try (Connection connection = IsolationFixtures.app()) {
            IsolationFixtures.setTenant(connection, IsolationFixtures.TENANT_A);
            assertThatThrownBy(() -> {
                try (Statement statement = connection.createStatement()) {
                    statement.executeUpdate("UPDATE branches SET tenant_id = '"
                            + IsolationFixtures.TENANT_B + "'");
                }
            }).isInstanceOf(SQLException.class);
        }
    }

    @Test
    @DisplayName("an update cannot reach another tenant's row at all")
    void updateCannotTouchAnotherTenantsRow() throws SQLException {
        try (Connection connection = IsolationFixtures.app()) {
            IsolationFixtures.setTenant(connection, IsolationFixtures.TENANT_A);
            try (Statement statement = connection.createStatement()) {
                // Deliberately unfiltered: the policy, not the WHERE clause, is
                // what must keep tenant B's row out of range.
                int affected = statement.executeUpdate("UPDATE branches SET city = 'Changed'");
                assertThat(affected).isOne();
            }
        }
    }
}
