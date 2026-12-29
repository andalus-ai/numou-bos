package tech.kayys.numou.bos.postgres;

import tech.kayys.numou.foundation.domain.tenant.TenantId;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Objects;

/**
 * Executes one tenant-scoped JDBC unit of work. Tenant context is transaction-local
 * and is established before application SQL so PostgreSQL FORCE RLS is effective.
 */
public final class JdbcTenantTransactionRunner {
    private final DataSource dataSource;

    public JdbcTenantTransactionRunner(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
    }

    public <T> T execute(TenantId tenantId, SqlWork<T> work) {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(work, "work");
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement statement = connection.prepareStatement(
                        "select set_config('numou.tenant_id', ?, true)")) {
                    statement.setString(1, tenantId.toString());
                    statement.execute();
                }
                T result = work.apply(connection);
                connection.commit();
                return result;
            } catch (Exception failure) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                if (failure instanceof RuntimeException runtime) throw runtime;
                throw new JdbcPersistenceException("Tenant transaction failed", failure);
            }
        } catch (SQLException failure) {
            throw new JdbcPersistenceException("Unable to execute tenant transaction", failure);
        }
    }

    @FunctionalInterface
    public interface SqlWork<T> {
        T apply(Connection connection) throws Exception;
    }
}
