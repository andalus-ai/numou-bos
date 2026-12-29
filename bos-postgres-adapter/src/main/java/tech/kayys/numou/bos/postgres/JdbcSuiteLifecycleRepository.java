package tech.kayys.numou.bos.postgres;

import tech.kayys.numou.bos.application.lifecycle.*;
import tech.kayys.numou.bos.domain.identity.SuiteId;
import tech.kayys.numou.bos.domain.identity.SuiteInstanceId;
import tech.kayys.numou.bos.domain.model.*;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

import java.sql.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * Tenant-scoped PostgreSQL lifecycle adapter. The suite revision and audit
 * idempotency record are committed in one database transaction.
 */
public final class JdbcSuiteLifecycleRepository implements SuiteLifecycleRepository {
    private final JdbcTenantTransactionRunner transactions;

    public JdbcSuiteLifecycleRepository(JdbcTenantTransactionRunner transactions) {
        this.transactions = Objects.requireNonNull(transactions);
    }

    @Override
    public CompletionStage<Optional<SuiteLifecycleSaveResult>> findReplay(
            TenantId tenantId, ManageSuiteCommand command) {
        Objects.requireNonNull(tenantId);
        Objects.requireNonNull(command);
        try {
            Optional<SuiteLifecycleSaveResult> result = transactions.execute(tenantId, connection -> {
                try (PreparedStatement statement = connection.prepareStatement("""
                        SELECT suite_instance_id, command_fingerprint, result_revision, result_status,
                               result_updated_at, result_configuration_revision,
                               result_configuration_schema_ref, result_configuration_content_digest,
                               result_configuration_external_ref, result_configuration_created_at
                        FROM bos_suite_lifecycle_audit
                        WHERE tenant_id=? AND command_id=?
                        """)) {
                    statement.setObject(1, tenantId.value());
                    statement.setObject(2, command.commandId());
                    try (ResultSet row = statement.executeQuery()) {
                        if (!row.next()) return Optional.empty();
                        if (!row.getString("command_fingerprint").equals(command.fingerprint())) {
                            throw new PersistenceConflictException(
                                    "Lifecycle command ID was reused with a different payload fingerprint");
                        }
                        SuiteInstanceId instanceId = SuiteInstanceId.of(
                                row.getObject("suite_instance_id", UUID.class));
                        SuiteInstance current = load(connection, tenantId, instanceId)
                                .orElseThrow(() -> new PersistenceConflictException(
                                        "Lifecycle audit references a missing suite instance"));
                        SuiteConfigurationRevision configuration = new SuiteConfigurationRevision(
                                row.getLong("result_configuration_revision"),
                                row.getString("result_configuration_schema_ref"),
                                row.getString("result_configuration_content_digest"),
                                row.getString("result_configuration_external_ref"),
                                row.getTimestamp("result_configuration_created_at").toInstant());
                        SuiteInstance originalResult = new SuiteInstance(current.tenantId(), current.id(),
                                current.suiteId(), current.suiteVersion(),
                                SuiteLifecycleStatus.valueOf(row.getString("result_status")),
                                row.getLong("result_revision"), current.selection(), configuration,
                                current.installations(), current.createdAt(),
                                row.getTimestamp("result_updated_at").toInstant());
                        return Optional.of(new SuiteLifecycleSaveResult(originalResult, true));
                    }
                }
            });
            return CompletableFuture.completedFuture(result);
        } catch (RuntimeException failure) {
            return CompletableFuture.failedFuture(failure);
        }
    }

    @Override
    public CompletionStage<SuiteLifecycleSaveResult> saveWithAudit(
            SuiteInstance instance, long expectedRevision, SuiteLifecycleAuditRecord auditRecord) {
        Objects.requireNonNull(instance);
        Objects.requireNonNull(auditRecord);
        if (!instance.tenantId().equals(auditRecord.tenantId())
                || !instance.id().equals(auditRecord.suiteInstanceId())
                || instance.revision() != auditRecord.toRevision()
                || expectedRevision != auditRecord.fromRevision()) {
            return CompletableFuture.failedFuture(new IllegalArgumentException(
                    "Lifecycle audit metadata does not describe the suite transition"));
        }
        try {
            SuiteLifecycleSaveResult result = transactions.execute(instance.tenantId(), connection -> {
                String update = """
                    UPDATE bos_suite_instances SET suite_id=?, suite_version=?, lifecycle_status=?,
                      revision=?, selection_revision=?, selection_captured_at=?, configuration_revision=?,
                      configuration_schema_ref=?, configuration_content_digest=?, configuration_external_ref=?,
                      configuration_created_at=?, updated_at=?
                    WHERE tenant_id=? AND id=? AND revision=?
                    """;
                try (PreparedStatement statement = connection.prepareStatement(update)) {
                    bindAggregate(statement, instance);
                    statement.setObject(13, instance.tenantId().value());
                    statement.setObject(14, instance.id().value());
                    statement.setLong(15, expectedRevision);
                    if (statement.executeUpdate() != 1) {
                        throw new PersistenceConflictException("Suite instance missing or revision conflict");
                    }
                }
                replaceChildren(connection, instance);
                insertAudit(connection, auditRecord, instance);
                return new SuiteLifecycleSaveResult(instance, false);
            });
            return CompletableFuture.completedFuture(result);
        } catch (RuntimeException failure) {
            if (isUniqueViolation(failure) || failure instanceof PersistenceConflictException) {
                return findReplay(instance.tenantId(), new ManageSuiteCommand(auditRecord.commandId(),
                        instance.id(), auditRecord.fromRevision(), auditRecord.action(),
                        auditRecord.action() == SuiteLifecycleAction.UPDATE_CONFIGURATION
                                ? instance.configuration() : null))
                        .thenCompose(replay -> replay.<CompletionStage<SuiteLifecycleSaveResult>>map(
                                CompletableFuture::completedFuture)
                                .orElseGet(() -> CompletableFuture.failedFuture(failure)));
            }
            return CompletableFuture.failedFuture(failure);
        }
    }

    @Override
    public CompletionStage<SuiteInstance> create(SuiteInstance instance) {
        Objects.requireNonNull(instance, "instance");
        if (instance.status() != SuiteLifecycleStatus.DRAFT || instance.revision() != 1
                || !instance.installations().isEmpty()) {
            return CompletableFuture.failedFuture(new IllegalArgumentException(
                    "A new suite instance must be a revision-1 DRAFT without Core installation references"));
        }
        try {
            SuiteInstance created = transactions.execute(instance.tenantId(), connection -> {
                try (PreparedStatement statement = connection.prepareStatement("""
                        INSERT INTO bos_suite_instances
                          (suite_id, suite_version, lifecycle_status, revision, selection_revision,
                           selection_captured_at, configuration_revision, configuration_schema_ref,
                           configuration_content_digest, configuration_external_ref, configuration_created_at,
                           updated_at, id, tenant_id, created_at)
                        VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                        """)) {
                    bindAggregate(statement, instance);
                    statement.setObject(13, instance.id().value());
                    statement.setObject(14, instance.tenantId().value());
                    statement.setTimestamp(15, Timestamp.from(instance.createdAt()));
                    statement.executeUpdate();
                }
                replaceChildren(connection, instance);
                return instance;
            });
            return CompletableFuture.completedFuture(created);
        } catch (RuntimeException failure) {
            if (isUniqueViolation(failure)) {
                return CompletableFuture.failedFuture(
                        new PersistenceConflictException("Suite instance already exists for this tenant and identifier"));
            }
            return CompletableFuture.failedFuture(failure);
        }
    }

    @Override
    public CompletionStage<Optional<SuiteInstance>> find(TenantId tenantId, SuiteInstanceId id) {
        try {
            return CompletableFuture.completedFuture(transactions.execute(tenantId,
                    connection -> load(connection, tenantId, id)));
        } catch (RuntimeException failure) {
            return CompletableFuture.failedFuture(failure);
        }
    }

    @Override
    public CompletionStage<SuiteInstance> save(SuiteInstance instance, long expectedRevision) {
        // Lifecycle-capable repository retains the canonical optimistic suite write contract.
        try {
            SuiteInstance saved = transactions.execute(instance.tenantId(), connection -> {
                String sql = """
                    UPDATE bos_suite_instances SET suite_id=?, suite_version=?, lifecycle_status=?,
                      revision=?, selection_revision=?, selection_captured_at=?, configuration_revision=?,
                      configuration_schema_ref=?, configuration_content_digest=?, configuration_external_ref=?,
                      configuration_created_at=?, updated_at=?
                    WHERE tenant_id=? AND id=? AND revision=?
                    """;
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    bindAggregate(statement, instance);
                    statement.setObject(13, instance.tenantId().value());
                    statement.setObject(14, instance.id().value());
                    statement.setLong(15, expectedRevision);
                    if (statement.executeUpdate() != 1)
                        throw new PersistenceConflictException("Suite instance missing or revision conflict");
                }
                replaceChildren(connection, instance);
                return instance;
            });
            return CompletableFuture.completedFuture(saved);
        } catch (RuntimeException failure) {
            return CompletableFuture.failedFuture(failure);
        }
    }

    private Optional<SuiteInstance> load(Connection connection, TenantId tenantId, SuiteInstanceId id)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT id, suite_id, suite_version, lifecycle_status, revision, selection_revision,
                  selection_captured_at, configuration_revision, configuration_schema_ref,
                  configuration_content_digest, configuration_external_ref, configuration_created_at,
                  created_at, updated_at
                FROM bos_suite_instances WHERE tenant_id=? AND id=?
                """)) {
            statement.setObject(1, tenantId.value());
            statement.setObject(2, id.value());
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) return Optional.empty();
                UUID instanceId = row.getObject("id", UUID.class);
                List<SelectedSuiteApplication> selected = new ArrayList<>();
                try (PreparedStatement child = connection.prepareStatement("""
                        SELECT application_id, version_constraint, required
                        FROM bos_suite_selected_applications
                        WHERE tenant_id=? AND suite_instance_id=? ORDER BY selection_position
                        """)) {
                    child.setObject(1, tenantId.value());
                    child.setObject(2, instanceId);
                    try (ResultSet items = child.executeQuery()) {
                        while (items.next()) selected.add(new SelectedSuiteApplication(
                                new SuiteApplicationReference(items.getString(1), items.getString(2)),
                                items.getBoolean(3)));
                    }
                }
                List<CoreInstallationReference> installations = new ArrayList<>();
                try (PreparedStatement child = connection.prepareStatement("""
                        SELECT application_id, core_installation_id FROM bos_suite_installation_references
                        WHERE tenant_id=? AND suite_instance_id=? ORDER BY application_id
                        """)) {
                    child.setObject(1, tenantId.value());
                    child.setObject(2, instanceId);
                    try (ResultSet items = child.executeQuery()) {
                        while (items.next()) installations.add(new CoreInstallationReference(items.getString(1), items.getString(2)));
                    }
                }
                return Optional.of(new SuiteInstance(tenantId, SuiteInstanceId.of(instanceId),
                        SuiteId.of(row.getObject("suite_id", UUID.class)),
                        SuiteVersion.of(row.getString("suite_version")),
                        SuiteLifecycleStatus.valueOf(row.getString("lifecycle_status")),
                        row.getLong("revision"),
                        new SuiteSelectionSnapshot(row.getLong("selection_revision"), selected,
                                row.getTimestamp("selection_captured_at").toInstant()),
                        new SuiteConfigurationRevision(row.getLong("configuration_revision"),
                                row.getString("configuration_schema_ref"), row.getString("configuration_content_digest"),
                                row.getString("configuration_external_ref"), row.getTimestamp("configuration_created_at").toInstant()),
                        installations, row.getTimestamp("created_at").toInstant(), row.getTimestamp("updated_at").toInstant()));
            }
        }
    }

    private static void bindAggregate(PreparedStatement statement, SuiteInstance instance) throws SQLException {
        statement.setObject(1, instance.suiteId().value());
        statement.setString(2, instance.suiteVersion().value());
        statement.setString(3, instance.status().name());
        statement.setLong(4, instance.revision());
        statement.setLong(5, instance.selection().revision());
        statement.setTimestamp(6, Timestamp.from(instance.selection().capturedAt()));
        statement.setLong(7, instance.configuration().revision());
        statement.setString(8, instance.configuration().schemaRef());
        statement.setString(9, instance.configuration().contentDigest());
        statement.setString(10, instance.configuration().externalReference());
        statement.setTimestamp(11, Timestamp.from(instance.configuration().createdAt()));
        statement.setTimestamp(12, Timestamp.from(instance.updatedAt()));
    }

    private static void replaceChildren(Connection connection, SuiteInstance instance) throws SQLException {
        try (PreparedStatement deleteRefs = connection.prepareStatement(
                    "DELETE FROM bos_suite_installation_references WHERE tenant_id=? AND suite_instance_id=?");
             PreparedStatement deleteApps = connection.prepareStatement(
                    "DELETE FROM bos_suite_selected_applications WHERE tenant_id=? AND suite_instance_id=?")) {
            deleteRefs.setObject(1, instance.tenantId().value());
            deleteRefs.setObject(2, instance.id().value());
            deleteRefs.executeUpdate();
            deleteApps.setObject(1, instance.tenantId().value());
            deleteApps.setObject(2, instance.id().value());
            deleteApps.executeUpdate();
        }
        try (PreparedStatement app = connection.prepareStatement("""
                    INSERT INTO bos_suite_selected_applications
                    (tenant_id, suite_instance_id, application_id, version_constraint, required, selection_position) VALUES (?,?,?,?,?,?)
                    """);
             PreparedStatement ref = connection.prepareStatement("""
                    INSERT INTO bos_suite_installation_references
                    (tenant_id, suite_instance_id, application_id, core_installation_id) VALUES (?,?,?,?)
                    """)) {
            int position = 0;
            for (SelectedSuiteApplication selected : instance.selection().applications()) {
                app.setObject(1, instance.tenantId().value());
                app.setObject(2, instance.id().value());
                app.setString(3, selected.reference().applicationId());
                app.setString(4, selected.reference().versionConstraint());
                app.setBoolean(5, selected.required());
                app.setInt(6, position++);
                app.addBatch();
            }
            app.executeBatch();
            for (CoreInstallationReference reference : instance.installations()) {
                ref.setObject(1, instance.tenantId().value());
                ref.setObject(2, instance.id().value());
                ref.setString(3, reference.applicationId());
                ref.setString(4, reference.installationId());
                ref.addBatch();
            }
            ref.executeBatch();
        }
    }

    private static void insertAudit(Connection connection, SuiteLifecycleAuditRecord audit, SuiteInstance result) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO bos_suite_lifecycle_audit
                (tenant_id, command_id, suite_instance_id, actor_id, correlation_id, action,
                 command_fingerprint, from_revision, to_revision, from_status, to_status,
                 configuration_revision, occurred_at, result_revision, result_status,
                 result_updated_at, result_configuration_revision, result_configuration_schema_ref,
                 result_configuration_content_digest, result_configuration_external_ref,
                 result_configuration_created_at)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """)) {
            statement.setObject(1, audit.tenantId().value());
            statement.setObject(2, audit.commandId());
            statement.setObject(3, audit.suiteInstanceId().value());
            statement.setString(4, audit.actorId());
            statement.setString(5, audit.correlationId());
            statement.setString(6, audit.action().name());
            statement.setString(7, audit.commandFingerprint());
            statement.setLong(8, audit.fromRevision());
            statement.setLong(9, audit.toRevision());
            statement.setString(10, audit.fromStatus().name());
            statement.setString(11, audit.toStatus().name());
            statement.setLong(12, audit.configurationRevision());
            statement.setTimestamp(13, Timestamp.from(audit.occurredAt()));
            statement.setLong(14, result.revision());
            statement.setString(15, result.status().name());
            statement.setTimestamp(16, Timestamp.from(result.updatedAt()));
            statement.setLong(17, result.configuration().revision());
            statement.setString(18, result.configuration().schemaRef());
            statement.setString(19, result.configuration().contentDigest());
            statement.setString(20, result.configuration().externalReference());
            statement.setTimestamp(21, Timestamp.from(result.configuration().createdAt()));
            statement.executeUpdate();
        }
    }

    private static boolean isUniqueViolation(Throwable failure) {
        for (Throwable current = failure; current != null; current = current.getCause()) {
            if (current instanceof SQLException sql && "23505".equals(sql.getSQLState())) return true;
        }
        return false;
    }
}
