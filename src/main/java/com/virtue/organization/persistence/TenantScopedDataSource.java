package com.virtue.organization.persistence;

import com.virtue.organization.security.TenantContext;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.DelegatingDataSource;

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
 * <h2>Why the scope is applied when the transaction begins, not when the
 * connection is handed out</h2>
 * {@code set_config(..., true)} is the parameterisable form of {@code SET LOCAL},
 * and it binds the value to the <em>current transaction</em>. Spring acquires the
 * connection first and only then calls {@code setAutoCommit(false)} to begin the
 * transaction — so a value set at acquisition time runs in its own implicit
 * transaction and is discarded immediately, leaving every query unscoped.
 *
 * <p>This class therefore proxies the connection and applies the scope on
 * {@code setAutoCommit(false)}, which is the moment the transaction actually
 * starts. An integration test asserts the setting is visible inside the
 * transaction, because the failure mode is silent: unscoped reads simply return
 * nothing, which looks like missing data rather than a broken guarantee.
 *
 * <h2>Why transaction-scoped rather than session-scoped</h2>
 * A session-level setting would survive on the pooled connection and leak into
 * whichever request borrowed it next. That failure is silent and would hand one
 * gym another gym's data.
 *
 * <h2>Ordering: the tenant must be established before the transaction begins</h2>
 * In production the filter chain guarantees this — the tenant is read from the
 * verified token before the request reaches a controller, and the transaction
 * starts inside the service method.
 *
 * <p>If the ordering is ever violated, or no tenant applies at all (operator work
 * runs without one), the scope is simply absent and the policies match no row.
 * The failure is in the safe direction: no data rather than everyone's. The
 * policies additionally treat a blank setting as no tenant (migration V6), so a
 * pooled connection reverting to blank between transactions yields an empty
 * result rather than a cast error.
 */
public class TenantScopedDataSource extends DelegatingDataSource {

    public TenantScopedDataSource(DataSource delegate) {
        super(delegate);
    }

    @Override
    public Connection getConnection() throws SQLException {
        return proxy(super.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return proxy(super.getConnection(username, password));
    }

    private Connection proxy(Connection connection) {
        return (Connection) Proxy.newProxyInstance(
                TenantScopedDataSource.class.getClassLoader(),
                new Class<?>[] {Connection.class},
                new TenantScopingHandler(connection));
    }

    /** Applies the tenant scope at the moment the transaction begins. */
    private record TenantScopingHandler(Connection delegate) implements InvocationHandler {

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            Object result;
            try {
                result = method.invoke(delegate, args);
            } catch (InvocationTargetException e) {
                throw e.getTargetException();
            }
            if ("setAutoCommit".equals(method.getName())
                    && args != null && args.length == 1 && Boolean.FALSE.equals(args[0])) {
                applyTenantScope();
            }
            return result;
        }

        private void applyTenantScope() throws SQLException {
            UUID tenantId = TenantContext.current().orElse(null);
            if (tenantId == null) {
                return;
            }
            // Bound as a parameter, never concatenated: the value arrives from a
            // token claim.
            try (PreparedStatement statement =
                    delegate.prepareStatement("SELECT set_config('virtue.tenant_id', ?, true)")) {
                statement.setString(1, tenantId.toString());
                statement.execute();
            }
        }
    }
}
