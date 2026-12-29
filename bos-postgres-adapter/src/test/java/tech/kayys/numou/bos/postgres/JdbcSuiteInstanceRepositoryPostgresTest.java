package tech.kayys.numou.bos.postgres;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.postgresql.ds.PGSimpleDataSource;
import tech.kayys.numou.bos.domain.identity.PublisherId;
import tech.kayys.numou.bos.domain.identity.SuiteId;
import tech.kayys.numou.bos.domain.identity.SuiteInstanceId;
import tech.kayys.numou.bos.domain.model.*;
import tech.kayys.numou.bos.application.lifecycle.*;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class JdbcSuiteInstanceRepositoryPostgresTest {
    private static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");
    private static final TenantId TENANT_A = TenantId.of(UUID.fromString("a0b1c2d3-e4f5-4678-9012-3456789abcde"));
    private static final TenantId TENANT_B = TenantId.of(UUID.fromString("b0b1c2d3-e4f5-4678-9012-3456789abcde"));

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static PGSimpleDataSource dataSource;
    static BosPostgresMigrationRunner migrationRunner;
    static JdbcSuiteInstanceRepository repository;

    @BeforeAll
    static void initializeDatabase() throws Exception {
        dataSource = new PGSimpleDataSource();
        dataSource.setURL(POSTGRES.getJdbcUrl());
        dataSource.setUser(POSTGRES.getUsername());
        dataSource.setPassword(POSTGRES.getPassword());
        migrationRunner = new BosPostgresMigrationRunner(dataSource);
        migrationRunner.migrate();
        repository = new JdbcSuiteInstanceRepository(new JdbcTenantTransactionRunner(dataSource));
    }

    @Test
    void migrationRunnerIsRepeatableAndTracksAppliedMigrations() throws Exception {
        int before;
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT count(*) FROM flyway_schema_history WHERE success = true")) {
            assertTrue(rows.next());
            before = rows.getInt(1);
        }
        assertTrue(before >= 1);
        migrationRunner.migrate();
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT count(*) FROM flyway_schema_history WHERE success = true")) {
            assertTrue(rows.next());
            assertEquals(before, rows.getInt(1));
        }
    }

    @Test
    void createsAndReadsAggregateAndSelectionSnapshotWithinTenant() {
        SuiteInstance instance = draft(TENANT_A);
        assertEquals(instance, repository.create(instance).toCompletableFuture().join());
        SuiteInstance loaded = repository.find(TENANT_A, instance.id()).toCompletableFuture().join().orElseThrow();
        assertEquals(instance.id(), loaded.id());
        assertEquals(instance.suiteId(), loaded.suiteId());
        assertEquals(instance.selection().applications(), loaded.selection().applications());
        assertEquals(instance.configuration().contentDigest(), loaded.configuration().contentDigest());
        assertTrue(loaded.installations().isEmpty());
    }

    @Test
    void duplicateCreationIsAConflictAndDoesNotOverwriteExistingAggregate() {
        SuiteInstance instance = draft(TENANT_A);
        repository.create(instance).toCompletableFuture().join();
        java.util.concurrent.CompletionException conflict = assertThrows(java.util.concurrent.CompletionException.class,
                () -> repository.create(instance).toCompletableFuture().join());
        assertInstanceOf(PersistenceConflictException.class, conflict.getCause());
        assertEquals(instance.revision(), repository.find(TENANT_A, instance.id()).toCompletableFuture()
                .join().orElseThrow().revision());
    }

    @Test
    void tenantIsolationHidesAnotherTenantsAggregate() {
        SuiteInstance instance = draft(TENANT_A);
        repository.create(instance).toCompletableFuture().join();
        assertTrue(repository.find(TENANT_B, instance.id()).toCompletableFuture().join().isEmpty());
    }


    @Test
    void optimisticRevisionCompareAndSetRejectsAStaleWriter() {
        SuiteInstance instance = draft(TENANT_A);
        repository.create(instance).toCompletableFuture().join();

        SuiteInstance next = instance.beginValidation(NOW.plusSeconds(1));
        repository.save(next, instance.revision()).toCompletableFuture().join();

        java.util.concurrent.CompletionException conflict = assertThrows(
                java.util.concurrent.CompletionException.class,
                () -> repository.save(next, instance.revision()).toCompletableFuture().join());
        assertInstanceOf(PersistenceConflictException.class, conflict.getCause());

        SuiteInstance persisted = repository.find(TENANT_A, instance.id())
                .toCompletableFuture().join().orElseThrow();
        assertEquals(next.revision(), persisted.revision());
        assertEquals(SuiteLifecycleStatus.VALIDATING, persisted.status());
    }

    @Test
    void childWriteFailureRollsBackAggregateAndPreviouslyDeletedChildren() throws Exception {
        SuiteInstance instance = draft(TENANT_A);
        repository.create(instance).toCompletableFuture().join();

        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE OR REPLACE FUNCTION bos_test_reject_selected_application()
                    RETURNS trigger LANGUAGE plpgsql AS '
                    BEGIN
                      IF NEW.application_id = ''numou.analytics'' THEN
                        RAISE EXCEPTION ''injected selected-application write failure'';
                      END IF;
                      RETURN NEW;
                    END;
                    '
                    """);
            statement.execute("""
                    CREATE TRIGGER bos_test_reject_selected_application
                    BEFORE INSERT ON bos_suite_selected_applications
                    FOR EACH ROW EXECUTE FUNCTION bos_test_reject_selected_application()
                    """);
        }

        try {
            SuiteInstance changed = instance.beginValidation(NOW.plusSeconds(1));
            assertThrows(java.util.concurrent.CompletionException.class,
                    () -> repository.save(changed, instance.revision()).toCompletableFuture().join());

            SuiteInstance persisted = repository.find(TENANT_A, instance.id())
                    .toCompletableFuture().join().orElseThrow();
            assertEquals(instance, persisted);
            assertEquals(instance.selection().applications(), persisted.selection().applications());
        } finally {
            try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
                statement.execute("DROP TRIGGER IF EXISTS bos_test_reject_selected_application ON bos_suite_selected_applications");
                statement.execute("DROP FUNCTION IF EXISTS bos_test_reject_selected_application()");
            }
        }
    }


    @Test
    void lifecycleAuditIsAtomicAndReplayReturnsOriginalTransitionSnapshot() {
        JdbcSuiteLifecycleRepository lifecycle = new JdbcSuiteLifecycleRepository(
                new JdbcTenantTransactionRunner(dataSource));
        SuiteInstance draft = draft(TENANT_A);
        lifecycle.create(draft).toCompletableFuture().join();

        SuiteInstance active = new SuiteInstance(draft.tenantId(), draft.id(), draft.suiteId(),
                draft.suiteVersion(), SuiteLifecycleStatus.ACTIVE, 2, draft.selection(),
                draft.configuration(),
                List.of(new CoreInstallationReference("numou.analytics", "core-install-1")),
                draft.createdAt(), NOW.plusSeconds(1));
        lifecycle.save(active, 1).toCompletableFuture().join();

        UUID commandId = UUID.randomUUID();
        ManageSuiteCommand command = new ManageSuiteCommand(commandId, active.id(), active.revision(),
                SuiteLifecycleAction.SUSPEND, null);
        SuiteInstance suspended = active.suspend(NOW.plusSeconds(2));
        SuiteLifecycleAuditRecord audit = new SuiteLifecycleAuditRecord(commandId, TENANT_A,
                active.id(), "actor-1", "correlation-1", SuiteLifecycleAction.SUSPEND,
                command.fingerprint(), active.revision(), suspended.revision(), active.status(),
                suspended.status(), suspended.configuration().revision(), NOW.plusSeconds(2));

        SuiteLifecycleSaveResult saved = lifecycle.saveWithAudit(suspended, active.revision(), audit)
                .toCompletableFuture().join();
        assertFalse(saved.replayed());
        assertEquals(SuiteLifecycleStatus.SUSPENDED, saved.instance().status());

        SuiteInstance resumed = suspended.resume(NOW.plusSeconds(3));
        lifecycle.save(resumed, suspended.revision()).toCompletableFuture().join();

        SuiteLifecycleSaveResult replay = lifecycle.findReplay(TENANT_A, command)
                .toCompletableFuture().join().orElseThrow();
        assertTrue(replay.replayed());
        assertEquals(suspended.revision(), replay.instance().revision());
        assertEquals(SuiteLifecycleStatus.SUSPENDED, replay.instance().status());
        assertEquals(SuiteLifecycleStatus.ACTIVE,
                lifecycle.find(TENANT_A, active.id()).toCompletableFuture().join().orElseThrow().status());

        ManageSuiteCommand altered = new ManageSuiteCommand(commandId, active.id(), active.revision(),
                SuiteLifecycleAction.ARCHIVE, null);
        assertThrows(java.util.concurrent.CompletionException.class,
                () -> lifecycle.findReplay(TENANT_A, altered).toCompletableFuture().join());
    }

    @Test
    void lifecycleAuditInsertFailureRollsBackSuiteRevision() throws Exception {
        JdbcSuiteLifecycleRepository lifecycle = new JdbcSuiteLifecycleRepository(
                new JdbcTenantTransactionRunner(dataSource));
        SuiteInstance draft = draft(TENANT_A);
        lifecycle.create(draft).toCompletableFuture().join();
        SuiteInstance active = new SuiteInstance(draft.tenantId(), draft.id(), draft.suiteId(),
                draft.suiteVersion(), SuiteLifecycleStatus.ACTIVE, 2, draft.selection(),
                draft.configuration(),
                List.of(new CoreInstallationReference("numou.analytics", "core-install-1")),
                draft.createdAt(), NOW.plusSeconds(1));
        lifecycle.save(active, 1).toCompletableFuture().join();

        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE OR REPLACE FUNCTION bos_test_reject_lifecycle_audit()
                    RETURNS trigger LANGUAGE plpgsql AS '
                    BEGIN
                      RAISE EXCEPTION ''injected lifecycle audit failure'';
                    END;
                    '
                    """);
            statement.execute("""
                    CREATE TRIGGER bos_test_reject_lifecycle_audit
                    BEFORE INSERT ON bos_suite_lifecycle_audit
                    FOR EACH ROW EXECUTE FUNCTION bos_test_reject_lifecycle_audit()
                    """);
        }

        try {
            UUID commandId = UUID.randomUUID();
            ManageSuiteCommand command = new ManageSuiteCommand(commandId, active.id(), active.revision(),
                    SuiteLifecycleAction.SUSPEND, null);
            SuiteInstance suspended = active.suspend(NOW.plusSeconds(2));
            SuiteLifecycleAuditRecord audit = new SuiteLifecycleAuditRecord(commandId, TENANT_A,
                    active.id(), "actor-1", "correlation-rollback", SuiteLifecycleAction.SUSPEND,
                    command.fingerprint(), active.revision(), suspended.revision(), active.status(),
                    suspended.status(), suspended.configuration().revision(), NOW.plusSeconds(2));

            assertThrows(java.util.concurrent.CompletionException.class,
                    () -> lifecycle.saveWithAudit(suspended, active.revision(), audit)
                            .toCompletableFuture().join());
            SuiteInstance persisted = lifecycle.find(TENANT_A, active.id())
                    .toCompletableFuture().join().orElseThrow();
            assertEquals(active.revision(), persisted.revision());
            assertEquals(SuiteLifecycleStatus.ACTIVE, persisted.status());
        } finally {
            try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
                statement.execute("DROP TRIGGER IF EXISTS bos_test_reject_lifecycle_audit ON bos_suite_lifecycle_audit");
                statement.execute("DROP FUNCTION IF EXISTS bos_test_reject_lifecycle_audit()");
            }
        }
    }

    private static SuiteInstance draft(TenantId tenantId) {
        SuiteId suiteId = SuiteId.generate();
        SuiteDefinition definition = new SuiteDefinition(suiteId, SuiteVersion.of("1.0.0"),
                PublisherId.of("andalus.ai"), "Retail", "Retail suite",
                List.of(new SuiteApplicationReference("numou.commerce", "^1.0.0")),
                List.of(new SuiteApplicationReference("numou.analytics", "^1.0.0")),
                "retail-config/v1", SuiteDefinitionStatus.PUBLISHED, NOW, NOW);
        SuiteSelectionSnapshot selection = SuiteSelectionSnapshot.fromDefinition(
                definition, List.of("numou.analytics"), NOW);
        SuiteConfigurationRevision configuration = new SuiteConfigurationRevision(
                1, "retail-config/v1", "sha256:abc", "config://tenant/retail/1", NOW);
        return SuiteInstance.draft(tenantId, SuiteInstanceId.generate(), suiteId,
                SuiteVersion.of("1.0.0"), selection, configuration, NOW);
    }
}
