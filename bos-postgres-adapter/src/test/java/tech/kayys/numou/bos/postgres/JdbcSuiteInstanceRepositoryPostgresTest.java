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
import tech.kayys.numou.foundation.domain.tenant.TenantId;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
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

    static JdbcSuiteInstanceRepository repository;

    @BeforeAll
    static void initializeDatabase() throws Exception {
        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setURL(POSTGRES.getJdbcUrl());
        dataSource.setUser(POSTGRES.getUsername());
        dataSource.setPassword(POSTGRES.getPassword());
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            String migration = Files.readString(Path.of("src/main/resources/db/migration/V1__bos_suite_persistence.sql"));
            statement.execute(migration);
        }
        repository = new JdbcSuiteInstanceRepository(new JdbcTenantTransactionRunner(dataSource));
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
