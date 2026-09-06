package com.virtue.organization.persistence;

import com.virtue.organization.security.TenantContext;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.DelegatingDataSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Publishes the current tenant to every database session so the row-level
 * security policies can see it.
 *
 * <p>This is the <strong>only</strong> place tenant scoping is applied, and it is
 * structural rather than something a developer opts into. A per-repository filter
 * would be one forgotten call away from a cross-tenant leak; a decorated
 * {@link DataSource} either wraps every connection or the application does not
 * start.
 *
 * <h2>Why {@code SET LOCAL}</h2>
 * The setting is transaction-scoped, so a pooled connection cannot carry one
 * tenant's scope into the next request that borrows it. That is the failure mode
 * that makes hand-rolled tenant scoping dangerous, and it is silent when it
 * happens.
 *
 * <h2>Why nothing is set outside a transaction</h2>
 * A non-local setting would survive on the pooled connection and leak. So outside
 * a transaction no tenant is published at all, the policies match no row, and
 * business tables read empty. Reading tenant data therefore requires a
 * transaction — deliberate, and the fail-closed direction: the mistake yields no
 * data rather than everyone's.
 */
public class TenantScopedDataSource extends DelegatingDataSource {

    public TenantScopedDataSource(DataSource delegate) {
        super(delegate);
    }

    @Override
    public Connection getConnection() throws SQLException {
        return applyTenantScope(super.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return applyTenantScope(super.getConnection(username, password));
    }

    private Connection applyTenantScope(Connection connection) throws SQLException {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            return connection;
        }
        UUID tenantId = TenantContext.current().orElse(null);
        if (tenantId == null) {
            // Operator work runs without a tenant. The policies keep the
            // tenant-scoped tables shut, which is the intended outcome.
            return connection;
        }
        // Bound as a parameter, never concatenated: the value arrives from a
        // token claim, and set_config is the parameterisable form of SET LOCAL.
        try (PreparedStatement statement =
                connection.prepareStatement("SELECT set_config('virtue.tenant_id', ?, true)")) {
            statement.setString(1, tenantId.toString());
            statement.execute();
        }
        return connection;
    }
}
