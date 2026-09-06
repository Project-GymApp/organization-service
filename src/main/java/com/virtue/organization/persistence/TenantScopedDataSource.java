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
 * Publishes the current tenant to the database session, where the row-level
 * security policies read it.
 *
 * <p>The scope is applied on {@code setAutoCommit(false)} rather than when the
 * connection is handed out: {@code SET LOCAL} binds to the current transaction,
 * and Spring acquires the connection before beginning one. Setting it earlier
 * runs in a throwaway implicit transaction and leaves every query unscoped —
 * silently, because unscoped reads return nothing rather than everything.
 *
 * <p>Transaction-scoped, so a pooled connection cannot carry one tenant's scope
 * into the request that borrows it next.
 */
public class TenantScopedDataSource extends DelegatingDataSource {

    public TenantScopedDataSource(DataSource delegate) {
        super(delegate);
    }

    @Override
    public Connection getConnection() throws SQLException {
        return scoped(super.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return scoped(super.getConnection(username, password));
    }

    private Connection scoped(Connection connection) {
        return (Connection) Proxy.newProxyInstance(
                TenantScopedDataSource.class.getClassLoader(),
                new Class<?>[] {Connection.class},
                new ApplyScopeWhenTransactionBegins(connection));
    }

    private record ApplyScopeWhenTransactionBegins(Connection delegate) implements InvocationHandler {

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            Object result;
            try {
                result = method.invoke(delegate, args);
            } catch (InvocationTargetException e) {
                throw e.getTargetException();
            }
            if (isTransactionBeginning(method, args)) {
                applyTenantScope();
            }
            return result;
        }

        private boolean isTransactionBeginning(Method method, Object[] args) {
            return "setAutoCommit".equals(method.getName())
                    && args != null && args.length == 1 && Boolean.FALSE.equals(args[0]);
        }

        private void applyTenantScope() throws SQLException {
            UUID tenantId = TenantContext.current().orElse(null);
            if (tenantId == null) {
                return;
            }
            try (PreparedStatement statement =
                    delegate.prepareStatement("SELECT set_config('virtue.tenant_id', ?, true)")) {
                statement.setString(1, tenantId.toString());
                statement.execute();
            }
        }
    }
}
