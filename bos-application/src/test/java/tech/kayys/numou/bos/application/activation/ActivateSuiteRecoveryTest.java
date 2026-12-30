package tech.kayys.numou.bos.application.activation;

import org.junit.jupiter.api.Test;
import tech.kayys.numou.bos.domain.identity.SuiteId;
import tech.kayys.numou.bos.domain.identity.SuiteInstanceId;
import tech.kayys.numou.bos.domain.model.*;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ActivateSuiteRecoveryTest {
    private static final Instant NOW = Instant.parse("2026-12-29T10:00:00Z");
    private static final TenantId TENANT = TenantId.of(UUID.fromString("c0b1c2d3-e4f5-4678-9012-3456789abcde"));
    private static final String APPLICATION = "numou.analytics";
    private static final String VERSION = "1.2.0";
    private static final String IDEMPOTENCY_KEY = "activation-recovery-test-key";

    @Test
    void activeSuiteReplayRepairsOperationReferenceAndDoesNotRequestInstallationAgain() {
        CoreInstallationReference reference = new CoreInstallationReference(APPLICATION, "core-install-42");
        SuiteInstance active = activeSuite(reference);
        MemoryOperationRepository operations = new MemoryOperationRepository();
        AtomicInteger coreRequests = new AtomicInteger();
        AtomicInteger enabledChecks = new AtomicInteger();

        ActivateSuiteService service = service(active, operations, coreRequests, enabledChecks, true);
        SuiteActivationResult result = service.activate(command()).toCompletableFuture().join();

        assertEquals(SuiteActivationResult.Outcome.REPLAYED, result.outcome());
        assertEquals(SuiteLifecycleStatus.ACTIVE, result.instance().status());
        assertEquals(SuiteActivationOperationStatus.ACTIVE, result.operation().status());
        assertEquals(List.of(reference), result.operation().installations());
        assertEquals(0, coreRequests.get(), "replay must not issue a duplicate Core installation request");
        assertEquals(1, enabledChecks.get(), "Core remains authoritative for enabled state");
    }

    @Test
    void activeSuiteReplayFailsClosedWhenCoreReportsInstallationDisabled() {
        CoreInstallationReference reference = new CoreInstallationReference(APPLICATION, "core-install-43");
        SuiteInstance active = activeSuite(reference);
        MemoryOperationRepository operations = new MemoryOperationRepository();
        AtomicInteger coreRequests = new AtomicInteger();
        AtomicInteger enabledChecks = new AtomicInteger();

        ActivateSuiteService service = service(active, operations, coreRequests, enabledChecks, false);
        CompletionException failure = assertThrows(CompletionException.class,
                () -> service.activate(command()).toCompletableFuture().join());

        assertInstanceOf(IllegalStateException.class, failure.getCause());
        assertEquals(0, coreRequests.get());
        assertEquals(1, enabledChecks.get());
        SuiteActivationOperation persisted = operations.operation;
        assertEquals(SuiteActivationOperationStatus.INSTALLING, persisted.status());
        assertEquals(List.of(reference), persisted.installations());
        assertNotEquals(SuiteActivationOperationStatus.ACTIVE, persisted.status());
    }

    @Test
    void explicitRecoveryUsesOperationIdAndRepairsActiveSuiteWithoutResolvingPackages() throws Exception {
        CoreInstallationReference reference = new CoreInstallationReference(APPLICATION, "core-install-44");
        SuiteInstance active = activeSuite(reference);
        MemoryOperationRepository operations = new MemoryOperationRepository();
        operations.operation = SuiteActivationOperation.start(UUID.randomUUID(), TENANT, active.id(),
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                        .digest(IDEMPOTENCY_KEY.getBytes(StandardCharsets.UTF_8))),
                "saas", List.of(new ResolvedSuiteApplication(APPLICATION, VERSION)), NOW);
        AtomicInteger coreRequests = new AtomicInteger();
        AtomicInteger enabledChecks = new AtomicInteger();

        ActivateSuiteService service = service(active, operations, coreRequests, enabledChecks, true);
        SuiteActivationResult result = service.recover(new RecoverSuiteActivationCommand(
                operations.operation.id())).toCompletableFuture().join();

        assertEquals(SuiteActivationResult.Outcome.REPLAYED, result.outcome());
        assertEquals(SuiteActivationOperationStatus.ACTIVE, result.operation().status());
        assertEquals(List.of(reference), result.operation().installations());
        assertEquals(0, coreRequests.get());
        assertEquals(1, enabledChecks.get());
    }

    private static ActivateSuiteService service(SuiteInstance instance, MemoryOperationRepository operations,
            AtomicInteger coreRequests, AtomicInteger enabledChecks, boolean enabled) {
        currentInstanceId = instance.id();
        SuiteInstanceRepository instances = new SuiteInstanceRepository() {
            @Override public CompletableFuture<Optional<SuiteInstance>> find(TenantId tenant, SuiteInstanceId id) {
                return CompletableFuture.completedFuture(
                        tenant.equals(TENANT) && id.equals(instance.id()) ? Optional.of(instance) : Optional.empty());
            }
            @Override public CompletableFuture<SuiteInstance> create(SuiteInstance value) {
                return CompletableFuture.failedFuture(new UnsupportedOperationException());
            }
            @Override public CompletableFuture<SuiteInstance> save(SuiteInstance value, long expectedRevision) {
                return CompletableFuture.failedFuture(new AssertionError("ACTIVE replay must not rewrite suite projection"));
            }
        };
        CoreApplicationInstallationPort core = new CoreApplicationInstallationPort() {
            @Override public CompletableFuture<CoreInstallationReference> request(TenantId tenant,
                    ResolvedSuiteApplication application, String idempotencyKey) {
                coreRequests.incrementAndGet();
                return CompletableFuture.completedFuture(new CoreInstallationReference(
                        application.applicationId(), "unexpected-duplicate"));
            }
            @Override public CompletableFuture<Boolean> allEnabled(TenantId tenant,
                    List<CoreInstallationReference> references) {
                enabledChecks.incrementAndGet();
                assertEquals(TENANT, tenant);
                assertEquals(instance.installations(), references);
                return CompletableFuture.completedFuture(enabled);
            }
        };
        return new ActivateSuiteService(
                () -> new SuiteActivationActor(TENANT, "actor-1", "correlation-1"),
                instances,
                operations,
                (actor, suite) -> CompletableFuture.completedFuture(null),
                (actor, suite) -> CompletableFuture.completedFuture(null),
                suite -> CompletableFuture.completedFuture(null),
                (tenant, host, selected) -> CompletableFuture.completedFuture(
                        List.of(new ResolvedSuiteApplication(APPLICATION, VERSION))),
                core,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static SuiteInstance activeSuite(CoreInstallationReference reference) {
        SuiteApplicationReference app = new SuiteApplicationReference(APPLICATION, "^1.0.0");
        SuiteSelectionSnapshot selection = new SuiteSelectionSnapshot(1,
                List.of(new SelectedSuiteApplication(app, true)), NOW);
        SuiteConfigurationRevision configuration = new SuiteConfigurationRevision(
                1, "suite-config/v1", "sha256:abc", "config://tenant/suite/1", NOW);
        return new SuiteInstance(TENANT, SuiteInstanceId.generate(), SuiteId.generate(),
                SuiteVersion.of("1.0.0"), SuiteLifecycleStatus.ACTIVE, 2, selection, configuration,
                List.of(reference), NOW, NOW.plusSeconds(1));
    }

    private static ActivateSuiteCommand command() {
        return new ActivateSuiteCommand(currentInstanceId, "saas", IDEMPOTENCY_KEY);
    }

    private static SuiteInstanceId currentInstanceId;

    private static final class MemoryOperationRepository implements SuiteActivationOperationRepository {
        private SuiteActivationOperation operation;

        @Override
        public CompletableFuture<CreateResult> createIfAbsent(SuiteActivationOperation candidate) {
            if (operation == null) {
                operation = candidate;
                return CompletableFuture.completedFuture(new CreateResult(true, operation));
            }
            if (!operation.packages().equals(candidate.packages())
                    || !operation.suiteInstanceId().equals(candidate.suiteInstanceId()))
                return CompletableFuture.failedFuture(new IllegalStateException("idempotency conflict"));
            return CompletableFuture.completedFuture(new CreateResult(false, operation));
        }

        @Override
        public CompletableFuture<Optional<SuiteActivationOperation>> find(TenantId tenant, UUID operationId) {
            return CompletableFuture.completedFuture(operation != null
                    && operation.tenantId().equals(tenant) && operation.id().equals(operationId)
                    ? Optional.of(operation) : Optional.empty());
        }

        @Override
        public CompletableFuture<List<SuiteActivationOperation>> findRecoverable(
                TenantId tenant, Instant updatedBefore, int limit) {
            if (limit < 1 || limit > 200)
                return CompletableFuture.failedFuture(new IllegalArgumentException("invalid limit"));
            if (operation == null || !operation.tenantId().equals(tenant)
                    || !operation.updatedAt().isBefore(updatedBefore)
                    || operation.status() == SuiteActivationOperationStatus.ACTIVE
                    || operation.status() == SuiteActivationOperationStatus.FAILED)
                return CompletableFuture.completedFuture(List.of());
            return CompletableFuture.completedFuture(List.of(operation).subList(0, Math.min(1, limit)));
        }

        @Override
        public CompletableFuture<Optional<SuiteActivationRecoveryClaim>> claimRecoverable(
                TenantId tenant, UUID operationId, String owner, UUID token, Instant now, Instant leaseUntil) {
            if (operation == null || !operation.tenantId().equals(tenant) || !operation.id().equals(operationId)
                    || operation.status() == SuiteActivationOperationStatus.ACTIVE
                    || operation.status() == SuiteActivationOperationStatus.FAILED)
                return CompletableFuture.completedFuture(Optional.empty());
            return CompletableFuture.completedFuture(Optional.of(new SuiteActivationRecoveryClaim(
                    tenant, operationId, owner, token, leaseUntil)));
        }

        @Override
        public CompletableFuture<Boolean> hasLiveClaim(TenantId tenant, UUID operationId,
                String owner, UUID token, Instant now) {
            return CompletableFuture.completedFuture(false);
        }

        @Override
        public CompletableFuture<Optional<SuiteActivationRecoveryClaim>> renewClaim(
                TenantId tenant, UUID operationId, String owner, UUID token, Instant now, Instant leaseUntil) {
            return CompletableFuture.completedFuture(Optional.empty());
        }

        @Override
        public CompletableFuture<Boolean> releaseClaim(
                TenantId tenant, UUID operationId, String owner, UUID token, Instant now) {
            return CompletableFuture.completedFuture(false);
        }

        @Override
        public CompletableFuture<SuiteActivationOperation> save(SuiteActivationOperation candidate,
                long expectedRevision) {
            if (operation == null || operation.revision() != expectedRevision
                    || candidate.revision() != expectedRevision + 1)
                return CompletableFuture.failedFuture(new IllegalStateException("revision conflict"));
            operation = candidate;
            return CompletableFuture.completedFuture(operation);
        }
    }
}
