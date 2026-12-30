package tech.kayys.numou.bos.postgres;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tech.kayys.numou.bos.domain.identity.PublisherId;
import tech.kayys.numou.bos.domain.identity.SuiteId;
import tech.kayys.numou.bos.domain.identity.SuiteInstanceId;
import tech.kayys.numou.bos.domain.model.*;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class JdbcSuiteActivationOperationPostgresTest {
    private static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");
    private static final TenantId TENANT_A = TenantId.of(UUID.fromString("c0b1c2d3-e4f5-4678-9012-3456789abcde"));
    private static final TenantId TENANT_B = TenantId.of(UUID.fromString("d0b1c2d3-e4f5-4678-9012-3456789abcde"));
    private static final TenantId DISCOVERY_TENANT = TenantId.of(UUID.fromString("e0b1c2d3-e4f5-4678-9012-3456789abcde"));

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static PGSimpleDataSource dataSource;
    static JdbcSuiteInstanceRepository instances;
    static JdbcSuiteActivationOperationRepository operations;

    @BeforeAll
    static void initializeDatabase() {
        dataSource = new PGSimpleDataSource();
        dataSource.setURL(POSTGRES.getJdbcUrl());
        dataSource.setUser(POSTGRES.getUsername());
        dataSource.setPassword(POSTGRES.getPassword());
        new BosPostgresMigrationRunner(dataSource).migrate();
        JdbcTenantTransactionRunner transactions = new JdbcTenantTransactionRunner(dataSource);
        instances = new JdbcSuiteInstanceRepository(transactions);
        operations = new JdbcSuiteActivationOperationRepository(transactions);
    }

    @Test
    void concurrentCreateWithSameIdempotencyKeyReturnsOneDurableOperation() throws Exception {
        SuiteInstance suite = createSuite(TENANT_A);
        SuiteActivationOperation first = operation(TENANT_A, suite.id(), "numou.analytics", "1.2.0");
        SuiteActivationOperation competing = new SuiteActivationOperation(UUID.randomUUID(), TENANT_A,
                suite.id(), first.idempotencyKeyHash(), first.hostProfile(), first.status(), first.revision(),
                first.packages(), List.of(), null, NOW, NOW);

        var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var a = executor.submit(() -> operations.createIfAbsent(first).toCompletableFuture().join());
            var b = executor.submit(() -> operations.createIfAbsent(competing).toCompletableFuture().join());
            var left = a.get();
            var right = b.get();
            assertTrue(left.created() ^ right.created());
            assertEquals(left.operation(), right.operation());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void idempotencyReplayRejectsDifferentResolvedPackageSnapshot() {
        SuiteInstance suite = createSuite(TENANT_A);
        SuiteActivationOperation first = operation(TENANT_A, suite.id(), "numou.analytics", "1.2.0");
        operations.createIfAbsent(first).toCompletableFuture().join();

        SuiteActivationOperation changed = new SuiteActivationOperation(UUID.randomUUID(), TENANT_A,
                suite.id(), first.idempotencyKeyHash(), first.hostProfile(), first.status(), first.revision(),
                List.of(new ResolvedSuiteApplication("numou.analytics", "1.2.1")), List.of(), null, NOW, NOW);
        assertInstanceOf(PersistenceConflictException.class,
                assertThrows(CompletionException.class,
                        () -> operations.createIfAbsent(changed).toCompletableFuture().join()).getCause());
    }

    @Test
    void packageSnapshotInsertFailureRollsBackOperationCreation() throws Exception {
        SuiteInstance suite = createSuite(TENANT_A);
        SuiteActivationOperation operation = operation(TENANT_A, suite.id(), "numou.analytics", "1.2.0");
        installTrigger("""
                CREATE OR REPLACE FUNCTION bos_test_reject_activation_package()
                RETURNS trigger LANGUAGE plpgsql AS '
                BEGIN
                  RAISE EXCEPTION ''injected activation package failure'';
                END;
                '
                """, """
                CREATE TRIGGER bos_test_reject_activation_package
                BEFORE INSERT ON bos_suite_activation_packages
                FOR EACH ROW EXECUTE FUNCTION bos_test_reject_activation_package()
                """);
        try {
            assertThrows(CompletionException.class,
                    () -> operations.createIfAbsent(operation).toCompletableFuture().join());
            assertEquals(0, count("SELECT count(*) FROM bos_suite_activation_operations WHERE id = '" +
                    operation.id() + "'"));
        } finally {
            dropTrigger("bos_suite_activation_packages", "bos_test_reject_activation_package");
        }
    }

    @Test
    void installationReferencesAndOperationRevisionCommitAtomically() throws Exception {
        SuiteInstance suite = createSuite(TENANT_A);
        SuiteActivationOperation started = operation(TENANT_A, suite.id(), "numou.analytics", "1.2.0");
        operations.createIfAbsent(started).toCompletableFuture().join();
        SuiteActivationOperation next = started.recordInstallation(
                new CoreInstallationReference("numou.analytics", "core-install-42"), NOW.plusSeconds(1));

        installTrigger("""
                CREATE OR REPLACE FUNCTION bos_test_reject_activation_reference()
                RETURNS trigger LANGUAGE plpgsql AS '
                BEGIN
                  RAISE EXCEPTION ''injected installation reference failure'';
                END;
                '
                """, """
                CREATE TRIGGER bos_test_reject_activation_reference
                BEFORE INSERT ON bos_suite_activation_installation_references
                FOR EACH ROW EXECUTE FUNCTION bos_test_reject_activation_reference()
                """);
        try {
            assertThrows(CompletionException.class,
                    () -> operations.save(next, started.revision()).toCompletableFuture().join());
            SuiteActivationOperation replay = operations.createIfAbsent(started).toCompletableFuture()
                    .join().operation();
            assertEquals(started.revision(), replay.revision());
            assertTrue(replay.installations().isEmpty());
            assertEquals(0, count("SELECT count(*) FROM bos_suite_activation_installation_references WHERE operation_id = '" +
                    started.id() + "'"));
        } finally {
            dropTrigger("bos_suite_activation_installation_references", "bos_test_reject_activation_reference");
        }

        operations.save(next, started.revision()).toCompletableFuture().join();
        SuiteActivationOperation persisted = operations.createIfAbsent(started).toCompletableFuture()
                .join().operation();
        assertEquals(next.revision(), persisted.revision());
        assertEquals(next.installations(), persisted.installations());
    }

    @Test
    void staleOperationWriterIsRejectedWithoutChangingPersistedSnapshot() {
        SuiteInstance suite = createSuite(TENANT_A);
        SuiteActivationOperation started = operation(TENANT_A, suite.id(), "numou.analytics", "1.2.0");
        operations.createIfAbsent(started).toCompletableFuture().join();
        SuiteActivationOperation next = started.recordInstallation(
                new CoreInstallationReference("numou.analytics", "core-install-43"), NOW.plusSeconds(1));
        operations.save(next, started.revision()).toCompletableFuture().join();

        assertInstanceOf(PersistenceConflictException.class,
                assertThrows(CompletionException.class,
                        () -> operations.save(next, started.revision()).toCompletableFuture().join()).getCause());
        SuiteActivationOperation persisted = operations.createIfAbsent(started).toCompletableFuture()
                .join().operation();
        assertEquals(next.revision(), persisted.revision());
        assertEquals(next.installations(), persisted.installations());
    }

    @Test
    void persistedCoreInstallationReferencesCannotBeRemovedByLaterWrites() {
        SuiteInstance suite = createSuite(TENANT_A);
        SuiteActivationOperation started = operation(TENANT_A, suite.id(), "numou.analytics", "1.2.0");
        operations.createIfAbsent(started).toCompletableFuture().join();
        SuiteActivationOperation installed = started.recordInstallation(
                new CoreInstallationReference("numou.analytics", "core-install-immutable"), NOW.plusSeconds(1));
        operations.save(installed, started.revision()).toCompletableFuture().join();

        SuiteActivationOperation regression = new SuiteActivationOperation(installed.id(), installed.tenantId(),
                installed.suiteInstanceId(), installed.idempotencyKeyHash(), installed.hostProfile(),
                SuiteActivationOperationStatus.INSTALLING, installed.revision() + 1, installed.packages(),
                List.of(), null, installed.createdAt(), NOW.plusSeconds(2));
        assertInstanceOf(PersistenceConflictException.class,
                assertThrows(CompletionException.class,
                        () -> operations.save(regression, installed.revision()).toCompletableFuture().join()).getCause());

        SuiteActivationOperation persisted = operations.createIfAbsent(started).toCompletableFuture()
                .join().operation();
        assertEquals(installed.installations(), persisted.installations());
    }

    @Test
    void identicalIdempotencyKeysAreIsolatedByTenant() {
        SuiteInstance tenantASuite = createSuite(TENANT_A);
        SuiteInstance tenantBSuite = createSuite(TENANT_B);
        SuiteActivationOperation tenantAOperation = operation(TENANT_A, tenantASuite.id(), "numou.analytics", "1.2.0");
        SuiteActivationOperation tenantBOperation = new SuiteActivationOperation(UUID.randomUUID(), TENANT_B,
                tenantBSuite.id(), tenantAOperation.idempotencyKeyHash(), tenantAOperation.hostProfile(),
                tenantAOperation.status(), tenantAOperation.revision(), tenantAOperation.packages(),
                List.of(), null, NOW, NOW);

        assertTrue(operations.createIfAbsent(tenantAOperation).toCompletableFuture().join().created());
        assertTrue(operations.createIfAbsent(tenantBOperation).toCompletableFuture().join().created());
        assertEquals(TENANT_B, operations.createIfAbsent(tenantBOperation).toCompletableFuture()
                .join().operation().tenantId());
    }

    @Test
    void operationLookupIsTenantScopedAndDoesNotRevealCrossTenantRecords() {
        SuiteInstance suiteA = createSuite(TENANT_A);
        SuiteActivationOperation operationA = operation(TENANT_A, suiteA.id(), "numou.analytics", "1.2.0");
        operations.createIfAbsent(operationA).toCompletableFuture().join();

        assertEquals(operationA, operations.find(TENANT_A, operationA.id()).toCompletableFuture().join().orElseThrow());
        assertTrue(operations.find(TENANT_B, operationA.id()).toCompletableFuture().join().isEmpty());
    }

    @Test
    void recoverableDiscoveryIsTenantScopedBoundedOrderedAndExcludesTerminalOperations() {
        SuiteActivationOperation requested = operationForTenant(DISCOVERY_TENANT, NOW);
        operations.createIfAbsent(requested).toCompletableFuture().join();

        SuiteActivationOperation installing = operationForTenant(DISCOVERY_TENANT, NOW.plusSeconds(1));
        operations.createIfAbsent(installing).toCompletableFuture().join();
        installing = installing.recordInstallation(
                new CoreInstallationReference("numou.analytics", "core-install-discovery-1"), NOW.plusSeconds(1));
        operations.save(installing, 1).toCompletableFuture().join();

        SuiteActivationOperation waiting = operationForTenant(DISCOVERY_TENANT, NOW.plusSeconds(2));
        operations.createIfAbsent(waiting).toCompletableFuture().join();
        waiting = waiting.recordInstallation(
                new CoreInstallationReference("numou.analytics", "core-install-discovery-2"), NOW.plusSeconds(2));
        operations.save(waiting, 1).toCompletableFuture().join();
        waiting = waiting.waitingForEnablement(NOW.plusSeconds(3));
        operations.save(waiting, 2).toCompletableFuture().join();

        SuiteActivationOperation active = operationForTenant(DISCOVERY_TENANT, NOW.plusSeconds(4));
        operations.createIfAbsent(active).toCompletableFuture().join();
        active = active.recordInstallation(
                new CoreInstallationReference("numou.analytics", "core-install-discovery-3"), NOW.plusSeconds(4));
        operations.save(active, 1).toCompletableFuture().join();
        active = active.activate(NOW.plusSeconds(5));
        operations.save(active, 2).toCompletableFuture().join();

        SuiteActivationOperation failed = operationForTenant(DISCOVERY_TENANT, NOW.plusSeconds(6));
        operations.createIfAbsent(failed).toCompletableFuture().join();
        failed = failed.fail("TEST_FAILURE", NOW.plusSeconds(6));
        operations.save(failed, 1).toCompletableFuture().join();

        var bounded = operations.findRecoverable(DISCOVERY_TENANT, NOW.plusSeconds(10), 2)
                .toCompletableFuture().join();
        assertEquals(List.of(requested.id(), installing.id()),
                bounded.stream().map(SuiteActivationOperation::id).toList());

        var all = operations.findRecoverable(DISCOVERY_TENANT, NOW.plusSeconds(10), 10)
                .toCompletableFuture().join();
        assertEquals(List.of(requested.id(), installing.id(), waiting.id()),
                all.stream().map(SuiteActivationOperation::id).toList());
        assertEquals(List.of(requested.id(), installing.id()),
                operations.findRecoverable(DISCOVERY_TENANT, NOW.plusSeconds(2), 10)
                        .toCompletableFuture().join().stream().map(SuiteActivationOperation::id).toList(),
                "cutoff is exclusive; entries exactly at the cutoff are omitted");
        assertTrue(operations.findRecoverable(TENANT_B, NOW.plusSeconds(10), 10)
                .toCompletableFuture().join().isEmpty(), "discovery must not cross tenant boundaries");
    }

    @Test
    void recoverableDiscoveryRejectsInvalidBounds() {
        assertThrows(IllegalArgumentException.class,
                () -> operations.findRecoverable(TENANT_A, NOW, 0));
        assertThrows(IllegalArgumentException.class,
                () -> operations.findRecoverable(TENANT_A, NOW, 201));
        assertThrows(NullPointerException.class,
                () -> operations.findRecoverable(TENANT_A, null, 10));
    }

    @Test
    void recoveryClaimsAreExclusiveTenantScopedAndDoNotMutateBusinessOperation() {
        SuiteActivationOperation operation = operationForTenant(TENANT_A);
        operations.createIfAbsent(operation).toCompletableFuture().join();
        UUID firstToken = UUID.randomUUID();
        UUID secondToken = UUID.randomUUID();
        Instant claimAt = NOW.plusSeconds(10);
        Instant firstExpiry = NOW.plusSeconds(40);

        var first = operations.claimRecoverable(TENANT_A, operation.id(), "operator-a",
                firstToken, claimAt, firstExpiry).toCompletableFuture().join().orElseThrow();
        assertEquals("operator-a", first.ownerId());
        assertEquals(firstToken, first.fencingToken());
        assertTrue(operations.claimRecoverable(TENANT_A, operation.id(), "operator-b",
                secondToken, claimAt, firstExpiry).toCompletableFuture().join().isEmpty());
        assertTrue(operations.claimRecoverable(TENANT_B, operation.id(), "operator-b",
                secondToken, claimAt, firstExpiry).toCompletableFuture().join().isEmpty());

        SuiteActivationOperation unchanged = operations.find(TENANT_A, operation.id())
                .toCompletableFuture().join().orElseThrow();
        assertEquals(operation.status(), unchanged.status());
        assertEquals(operation.updatedAt(), unchanged.updatedAt());
        assertEquals(operation.revision(), unchanged.revision());
    }

    @Test
    void concurrentOperatorsCannotAcquireTheSameLiveRecoveryLease() throws Exception {
        SuiteActivationOperation operation = operationForTenant(TENANT_A);
        operations.createIfAbsent(operation).toCompletableFuture().join();
        Instant at = NOW.plusSeconds(10);
        var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> operations.claimRecoverable(TENANT_A, operation.id(),
                    "operator-a", UUID.randomUUID(), at, at.plusSeconds(30)).toCompletableFuture().join());
            var second = executor.submit(() -> operations.claimRecoverable(TENANT_A, operation.id(),
                    "operator-b", UUID.randomUUID(), at, at.plusSeconds(30)).toCompletableFuture().join());
            var a = first.get();
            var b = second.get();
            assertTrue(a.isPresent() ^ b.isPresent(), "exactly one concurrent operator may hold the lease");
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void expiredClaimCanBeReclaimedAndOldFencingTokenCannotRenewOrRelease() {
        SuiteActivationOperation operation = operationForTenant(TENANT_A);
        operations.createIfAbsent(operation).toCompletableFuture().join();
        Instant firstAt = NOW.plusSeconds(10);
        Instant firstExpiry = NOW.plusSeconds(20);
        UUID firstToken = UUID.randomUUID();
        UUID replacementToken = UUID.randomUUID();

        operations.claimRecoverable(TENANT_A, operation.id(), "operator-a", firstToken,
                firstAt, firstExpiry).toCompletableFuture().join().orElseThrow();

        // Exact expiry is considered expired (lease_until <= now).
        Instant reclaimAt = firstExpiry;
        var replacement = operations.claimRecoverable(TENANT_A, operation.id(), "operator-b",
                replacementToken, reclaimAt, reclaimAt.plusSeconds(30)).toCompletableFuture().join().orElseThrow();
        assertEquals("operator-b", replacement.ownerId());
        assertEquals(replacementToken, replacement.fencingToken());

        assertTrue(operations.renewClaim(TENANT_A, operation.id(), "operator-a", firstToken,
                reclaimAt.plusSeconds(1), reclaimAt.plusSeconds(50)).toCompletableFuture().join().isEmpty());
        assertFalse(operations.releaseClaim(TENANT_A, operation.id(), "operator-a", firstToken,
                reclaimAt.plusSeconds(1)).toCompletableFuture().join());
        assertTrue(operations.releaseClaim(TENANT_A, operation.id(), "operator-b", replacementToken,
                reclaimAt.plusSeconds(1)).toCompletableFuture().join());
    }

    @Test
    void onlyCurrentOwnerAndFencingTokenCanRenewLiveLease() {
        SuiteActivationOperation operation = operationForTenant(TENANT_A);
        operations.createIfAbsent(operation).toCompletableFuture().join();
        Instant at = NOW.plusSeconds(10);
        UUID token = UUID.randomUUID();
        operations.claimRecoverable(TENANT_A, operation.id(), "operator-a", token,
                at, at.plusSeconds(20)).toCompletableFuture().join().orElseThrow();

        assertTrue(operations.renewClaim(TENANT_A, operation.id(), "operator-b", token,
                at.plusSeconds(1), at.plusSeconds(40)).toCompletableFuture().join().isEmpty());
        assertTrue(operations.renewClaim(TENANT_A, operation.id(), "operator-a", UUID.randomUUID(),
                at.plusSeconds(1), at.plusSeconds(40)).toCompletableFuture().join().isEmpty());
        var renewed = operations.renewClaim(TENANT_A, operation.id(), "operator-a", token,
                at.plusSeconds(1), at.plusSeconds(40)).toCompletableFuture().join().orElseThrow();
        assertEquals(at.plusSeconds(40), renewed.leaseUntil());
    }

    @Test
    void liveClaimValidationRequiresExactTenantOwnerTokenAndUnexpiredLease() {
        SuiteActivationOperation operation = operationForTenant(TENANT_A);
        operations.createIfAbsent(operation).toCompletableFuture().join();
        Instant claimedAt = NOW.plusSeconds(100);
        Instant leaseUntil = claimedAt.plusSeconds(30);
        UUID token = UUID.randomUUID();
        operations.claimRecoverable(TENANT_A, operation.id(), "operator-a", token,
                claimedAt, leaseUntil).toCompletableFuture().join().orElseThrow();

        assertTrue(operations.hasLiveClaim(TENANT_A, operation.id(), "operator-a", token,
                claimedAt.plusSeconds(1)).toCompletableFuture().join());
        assertFalse(operations.hasLiveClaim(TENANT_B, operation.id(), "operator-a", token,
                claimedAt.plusSeconds(1)).toCompletableFuture().join());
        assertFalse(operations.hasLiveClaim(TENANT_A, operation.id(), "operator-b", token,
                claimedAt.plusSeconds(1)).toCompletableFuture().join());
        assertFalse(operations.hasLiveClaim(TENANT_A, operation.id(), "operator-a", UUID.randomUUID(),
                claimedAt.plusSeconds(1)).toCompletableFuture().join());
        assertFalse(operations.hasLiveClaim(TENANT_A, operation.id(), "operator-a", token,
                leaseUntil).toCompletableFuture().join(), "lease expiry is exclusive");
    }

    @Test
    void liveClaimValidationRejectsTerminalOperationEvenBeforeLeaseExpiry() {
        SuiteActivationOperation operation = operationForTenant(TENANT_A);
        operations.createIfAbsent(operation).toCompletableFuture().join();
        Instant claimedAt = NOW.plusSeconds(200);
        UUID token = UUID.randomUUID();
        operations.claimRecoverable(TENANT_A, operation.id(), "operator-a", token,
                claimedAt, claimedAt.plusSeconds(60)).toCompletableFuture().join().orElseThrow();

        SuiteActivationOperation failed = operation.fail("OPERATOR_TERMINAL", claimedAt.plusSeconds(1));
        operations.save(failed, operation.revision()).toCompletableFuture().join();

        assertFalse(operations.hasLiveClaim(TENANT_A, operation.id(), "operator-a", token,
                claimedAt.plusSeconds(2)).toCompletableFuture().join());
    }

    private static SuiteActivationOperation operationForTenant(TenantId tenant, Instant createdAt) {
        SuiteInstance suite = createSuite(tenant);
        return SuiteActivationOperation.start(UUID.randomUUID(), tenant, suite.id(),
                UUID.randomUUID().toString().replace("-", "").repeat(2), "saas",
                List.of(new ResolvedSuiteApplication("numou.analytics", "1.2.0")), createdAt);
    }

    private static SuiteActivationOperation operationForTenant(TenantId tenant) {
        SuiteInstance suite = createSuite(tenant);
        return operation(tenant, suite.id(), "numou.analytics", "1.2.0");
    }

    private static SuiteActivationOperation operation(TenantId tenant, SuiteInstanceId suiteId,
            String applicationId, String version) {
        return SuiteActivationOperation.start(UUID.randomUUID(), tenant, suiteId,
                UUID.randomUUID().toString().replace("-", "").repeat(2), "saas", 
                List.of(new ResolvedSuiteApplication(applicationId, version)), NOW);
    }

    private static SuiteInstance createSuite(TenantId tenant) {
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
        SuiteInstance suite = SuiteInstance.draft(tenant, SuiteInstanceId.generate(), suiteId,
                SuiteVersion.of("1.0.0"), selection, configuration, NOW);
        return instances.create(suite).toCompletableFuture().join();
    }

    private static void installTrigger(String functionSql, String triggerSql) throws Exception {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute(functionSql);
            statement.execute(triggerSql);
        }
    }

    private static void dropTrigger(String table, String trigger) throws Exception {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("DROP TRIGGER IF EXISTS " + trigger + " ON " + table);
            statement.execute("DROP FUNCTION IF EXISTS " + trigger + "()");
        }
    }

    private static long count(String sql) throws Exception {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(sql)) {
            assertTrue(rows.next());
            return rows.getLong(1);
        }
    }
}
