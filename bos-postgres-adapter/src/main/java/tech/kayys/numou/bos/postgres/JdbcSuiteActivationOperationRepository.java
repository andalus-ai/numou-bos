package tech.kayys.numou.bos.postgres;

import tech.kayys.numou.bos.application.activation.SuiteActivationOperationRepository;
import tech.kayys.numou.bos.domain.identity.SuiteInstanceId;
import tech.kayys.numou.bos.domain.model.CoreInstallationReference;
import tech.kayys.numou.bos.domain.model.ResolvedSuiteApplication;
import tech.kayys.numou.bos.domain.model.SuiteActivationOperation;
import tech.kayys.numou.bos.domain.model.SuiteActivationOperationStatus;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * PostgreSQL adapter for durable activation orchestration. Package resolution is
 * snapshotted once; only opaque Core installation references and operation state
 * may change after creation.
 */
public final class JdbcSuiteActivationOperationRepository implements SuiteActivationOperationRepository {
    private final JdbcTenantTransactionRunner transactions;

    public JdbcSuiteActivationOperationRepository(JdbcTenantTransactionRunner transactions) {
        this.transactions = Objects.requireNonNull(transactions, "transactions");
    }

    @Override
    public CompletionStage<CreateResult> createIfAbsent(SuiteActivationOperation operation) {
        Objects.requireNonNull(operation, "operation");
        try {
            CreateResult result;
            try {
                result = transactions.execute(operation.tenantId(), connection -> {
                    insertOperation(connection, operation);
                    insertPackages(connection, operation);
                    return new CreateResult(true, operation);
                });
            } catch (JdbcPersistenceException failure) {
                if (!isUniqueViolation(failure)) throw failure;
                result = transactions.execute(operation.tenantId(), connection -> {
                    SuiteActivationOperation existing = findByIdempotencyKey(connection,
                            operation.tenantId(), operation.idempotencyKeyHash())
                            .orElseThrow(() -> new PersistenceConflictException(
                                    "Activation operation identity already exists"));
                    requireSameRequest(existing, operation);
                    return new CreateResult(false, existing);
                });
            }
            return CompletableFuture.completedFuture(result);
        } catch (RuntimeException failure) {
            return CompletableFuture.failedFuture(failure);
        }
    }

    @Override
    public CompletionStage<SuiteActivationOperation> save(SuiteActivationOperation operation, long expectedRevision) {
        Objects.requireNonNull(operation, "operation");
        try {
            SuiteActivationOperation saved = transactions.execute(operation.tenantId(), connection -> {
                SuiteActivationOperation current = load(connection, operation.tenantId(), operation.id())
                        .orElseThrow(() -> new PersistenceConflictException("Activation operation does not exist"));
                requireSameIdentityAndPackages(current, operation);
                String update = """
                    UPDATE bos_suite_activation_operations
                    SET operation_status=?, revision=?, failure_code=?, updated_at=?
                    WHERE tenant_id=? AND id=? AND revision=?
                    """;
                try (PreparedStatement statement = connection.prepareStatement(update)) {
                    statement.setString(1, operation.status().name());
                    statement.setLong(2, operation.revision());
                    statement.setString(3, operation.failureCode());
                    statement.setTimestamp(4, Timestamp.from(operation.updatedAt()));
                    statement.setObject(5, operation.tenantId().value());
                    statement.setObject(6, operation.id());
                    statement.setLong(7, expectedRevision);
                    if (statement.executeUpdate() != 1) {
                        throw new PersistenceConflictException("Activation operation revision conflict");
                    }
                }
                replaceInstallationReferences(connection, operation);
                return operation;
            });
            return CompletableFuture.completedFuture(saved);
        } catch (RuntimeException failure) {
            return CompletableFuture.failedFuture(failure);
        }
    }

    @Override
    public CompletionStage<Optional<SuiteActivationOperation>> find(TenantId tenantId, UUID operationId) {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(operationId, "operationId");
        try {
            Optional<SuiteActivationOperation> found = transactions.execute(tenantId,
                    connection -> load(connection, tenantId, operationId));
            return CompletableFuture.completedFuture(found);
        } catch (RuntimeException failure) {
            return CompletableFuture.failedFuture(failure);
        }
    }

    @Override
    public CompletionStage<List<SuiteActivationOperation>> findRecoverable(
            TenantId tenantId, Instant updatedBefore, int limit) {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(updatedBefore, "updatedBefore");
        if (limit < 1 || limit > 200)
            throw new IllegalArgumentException("recovery discovery limit must be between 1 and 200");
        try {
            List<SuiteActivationOperation> found = transactions.execute(tenantId, connection -> {
                List<UUID> ids = new ArrayList<>();
                try (PreparedStatement statement = connection.prepareStatement("""
                        SELECT id
                        FROM bos_suite_activation_operations
                        WHERE tenant_id=?
                          AND operation_status IN ('REQUESTED','INSTALLING','WAITING_FOR_ENABLEMENT')
                          AND updated_at < ?
                        ORDER BY updated_at ASC, created_at ASC, id ASC
                        LIMIT ?
                        """)) {
                    statement.setObject(1, tenantId.value());
                    statement.setTimestamp(2, Timestamp.from(updatedBefore));
                    statement.setInt(3, limit);
                    try (ResultSet rows = statement.executeQuery()) {
                        while (rows.next()) ids.add(rows.getObject(1, UUID.class));
                    }
                }
                List<SuiteActivationOperation> operations = new ArrayList<>(ids.size());
                for (UUID id : ids) {
                    load(connection, tenantId, id)
                            .filter(operation -> isRecoverable(operation.status())
                                    && operation.updatedAt().isBefore(updatedBefore))
                            .ifPresent(operations::add);
                }
                return List.copyOf(operations);
            });
            return CompletableFuture.completedFuture(found);
        } catch (RuntimeException failure) {
            return CompletableFuture.failedFuture(failure);
        }
    }

    private void insertOperation(Connection connection, SuiteActivationOperation operation) throws SQLException {
        String sql = """
            INSERT INTO bos_suite_activation_operations
            (id, tenant_id, suite_instance_id, idempotency_key_sha256, host_profile,
             operation_status, revision, failure_code, created_at, updated_at)
            VALUES (?,?,?,?,?,?,?,?,?,?)
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, operation.id());
            statement.setObject(2, operation.tenantId().value());
            statement.setObject(3, operation.suiteInstanceId().value());
            statement.setString(4, operation.idempotencyKeyHash());
            statement.setString(5, operation.hostProfile());
            statement.setString(6, operation.status().name());
            statement.setLong(7, operation.revision());
            statement.setString(8, operation.failureCode());
            statement.setTimestamp(9, Timestamp.from(operation.createdAt()));
            statement.setTimestamp(10, Timestamp.from(operation.updatedAt()));
            statement.executeUpdate();
        }
    }

    private void insertPackages(Connection connection, SuiteActivationOperation operation) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO bos_suite_activation_packages
                (tenant_id, operation_id, application_id, package_version) VALUES (?,?,?,?)
                """)) {
            for (ResolvedSuiteApplication resolved : operation.packages()) {
                statement.setObject(1, operation.tenantId().value());
                statement.setObject(2, operation.id());
                statement.setString(3, resolved.applicationId());
                statement.setString(4, resolved.packageVersion());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private Optional<SuiteActivationOperation> findByIdempotencyKey(Connection connection,
            TenantId tenantId, String keyHash) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT id FROM bos_suite_activation_operations
                WHERE tenant_id=? AND idempotency_key_sha256=?
                """)) {
            statement.setObject(1, tenantId.value());
            statement.setString(2, keyHash);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? load(connection, tenantId, row.getObject(1, UUID.class)) : Optional.empty();
            }
        }
    }

    private Optional<SuiteActivationOperation> load(Connection connection, TenantId tenantId, UUID id)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT id, suite_instance_id, idempotency_key_sha256, host_profile, operation_status,
                       revision, failure_code, created_at, updated_at
                FROM bos_suite_activation_operations WHERE tenant_id=? AND id=?
                """)) {
            statement.setObject(1, tenantId.value());
            statement.setObject(2, id);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) return Optional.empty();
                UUID operationId = row.getObject("id", UUID.class);
                List<ResolvedSuiteApplication> packages = new ArrayList<>();
                try (PreparedStatement child = connection.prepareStatement("""
                        SELECT application_id, package_version FROM bos_suite_activation_packages
                        WHERE tenant_id=? AND operation_id=? ORDER BY application_id
                        """)) {
                    child.setObject(1, tenantId.value());
                    child.setObject(2, operationId);
                    try (ResultSet items = child.executeQuery()) {
                        while (items.next()) packages.add(new ResolvedSuiteApplication(items.getString(1), items.getString(2)));
                    }
                }
                List<CoreInstallationReference> installations = new ArrayList<>();
                try (PreparedStatement child = connection.prepareStatement("""
                        SELECT application_id, core_installation_id
                        FROM bos_suite_activation_installation_references
                        WHERE tenant_id=? AND operation_id=? ORDER BY application_id
                        """)) {
                    child.setObject(1, tenantId.value());
                    child.setObject(2, operationId);
                    try (ResultSet items = child.executeQuery()) {
                        while (items.next()) installations.add(new CoreInstallationReference(items.getString(1), items.getString(2)));
                    }
                }
                return Optional.of(new SuiteActivationOperation(operationId, tenantId,
                        SuiteInstanceId.of(row.getObject("suite_instance_id", UUID.class)),
                        row.getString("idempotency_key_sha256"), row.getString("host_profile"),
                        SuiteActivationOperationStatus.valueOf(row.getString("operation_status")),
                        row.getLong("revision"), packages, installations, row.getString("failure_code"),
                        row.getTimestamp("created_at").toInstant(), row.getTimestamp("updated_at").toInstant()));
            }
        }
    }

    private void replaceInstallationReferences(Connection connection, SuiteActivationOperation operation)
            throws SQLException {
        try (PreparedStatement delete = connection.prepareStatement("""
                DELETE FROM bos_suite_activation_installation_references
                WHERE tenant_id=? AND operation_id=?
                """)) {
            delete.setObject(1, operation.tenantId().value());
            delete.setObject(2, operation.id());
            delete.executeUpdate();
        }
        try (PreparedStatement insert = connection.prepareStatement("""
                INSERT INTO bos_suite_activation_installation_references
                (tenant_id, operation_id, application_id, core_installation_id) VALUES (?,?,?,?)
                """)) {
            for (CoreInstallationReference reference : operation.installations()) {
                insert.setObject(1, operation.tenantId().value());
                insert.setObject(2, operation.id());
                insert.setString(3, reference.applicationId());
                insert.setString(4, reference.installationId());
                insert.addBatch();
            }
            insert.executeBatch();
        }
    }

    private static void requireSameRequest(SuiteActivationOperation existing, SuiteActivationOperation candidate) {
        if (!existing.suiteInstanceId().equals(candidate.suiteInstanceId())
                || !existing.hostProfile().equals(candidate.hostProfile())
                || !existing.packages().equals(candidate.packages())) {
            throw new PersistenceConflictException(
                    "Idempotency key was reused with a different suite, host profile or resolved package snapshot");
        }
    }

    private static void requireSameIdentityAndPackages(SuiteActivationOperation current,
            SuiteActivationOperation candidate) {
        if (!current.id().equals(candidate.id())
                || !current.tenantId().equals(candidate.tenantId())
                || !current.suiteInstanceId().equals(candidate.suiteInstanceId())
                || !current.idempotencyKeyHash().equals(candidate.idempotencyKeyHash())
                || !current.hostProfile().equals(candidate.hostProfile())
                || !current.packages().equals(candidate.packages())
                || !candidate.installations().containsAll(current.installations())
                || candidate.revision() != expectedNextRevision(current.revision())
                || candidate.createdAt().compareTo(current.createdAt()) != 0
                || candidate.updatedAt().isBefore(current.updatedAt())) {
            throw new PersistenceConflictException("Activation operation identity, package snapshot or revision is invalid");
        }
    }

    private static boolean isRecoverable(SuiteActivationOperationStatus status) {
        return status == SuiteActivationOperationStatus.REQUESTED
                || status == SuiteActivationOperationStatus.INSTALLING
                || status == SuiteActivationOperationStatus.WAITING_FOR_ENABLEMENT;
    }

    private static long expectedNextRevision(long revision) {
        return Math.addExact(revision, 1);
    }

    private static boolean isUniqueViolation(Throwable failure) {
        for (Throwable current = failure; current != null; current = current.getCause()) {
            if (current instanceof SQLException sql && "23505".equals(sql.getSQLState())) return true;
        }
        return false;
    }
}
