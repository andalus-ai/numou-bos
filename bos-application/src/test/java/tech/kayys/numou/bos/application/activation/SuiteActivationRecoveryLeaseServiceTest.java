package tech.kayys.numou.bos.application.activation;

import org.junit.jupiter.api.Test;
import tech.kayys.numou.bos.domain.identity.SuiteId;
import tech.kayys.numou.bos.domain.identity.SuiteInstanceId;
import tech.kayys.numou.bos.domain.model.*;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class SuiteActivationRecoveryLeaseServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-30T00:00:00Z");
    private static final TenantId TENANT = TenantId.of(UUID.fromString("c0b1c2d3-e4f5-4678-9012-3456789abcde"));

    @Test
    void derivesTenantAndOwnerFromVerifiedActorAndAuthorizesBeforeClaim() {
        SuiteInstance instance = suite();
        SuiteActivationOperation operation = operation(instance);
        MemoryOperations operations = new MemoryOperations(operation);
        AtomicInteger authorizationCalls = new AtomicInteger();
        SuiteActivationRecoveryLeaseService service = service(instance, operations,
                (actor, suite) -> {
                    authorizationCalls.incrementAndGet();
                    assertEquals("verified-operator", actor.actorId());
                    assertEquals(TENANT, actor.tenantId());
                    return CompletableFuture.completedFuture(null);
                });

        SuiteActivationRecoveryClaim claim = service.claim(new ClaimSuiteActivationRecoveryCommand(
                operation.id(), java.time.Duration.ofMinutes(1))).toCompletableFuture().join().orElseThrow();

        assertEquals(TENANT, claim.tenantId());
        assertEquals("verified-operator", claim.ownerId());
        assertEquals(operation.id(), claim.operationId());
        assertEquals(NOW.plusSeconds(60), claim.leaseUntil());
        assertEquals(1, authorizationCalls.get());
    }

    @Test
    void authorizationFailurePreventsClaimMutation() {
        SuiteInstance instance = suite();
        SuiteActivationOperation operation = operation(instance);
        MemoryOperations operations = new MemoryOperations(operation);
        SuiteActivationRecoveryLeaseService service = service(instance, operations,
                (actor, suite) -> CompletableFuture.failedFuture(new SecurityException("denied")));

        assertThrows(java.util.concurrent.CompletionException.class, () ->
                service.claim(new ClaimSuiteActivationRecoveryCommand(
                        operation.id(), java.time.Duration.ofSeconds(30))).toCompletableFuture().join());
        assertNull(operations.claim);
    }

    @Test
    void renewAndReleaseAreBoundToVerifiedOwnerAndFencingToken() {
        SuiteInstance instance = suite();
        SuiteActivationOperation operation = operation(instance);
        MemoryOperations operations = new MemoryOperations(operation);
        SuiteActivationRecoveryLeaseService service = service(instance, operations,
                (actor, suite) -> CompletableFuture.completedFuture(null));
        SuiteActivationRecoveryClaim claim = service.claim(new ClaimSuiteActivationRecoveryCommand(
                operation.id(), java.time.Duration.ofSeconds(30))).toCompletableFuture().join().orElseThrow();

        var renewed = service.renew(new RenewSuiteActivationRecoveryClaimCommand(
                operation.id(), claim.fencingToken(), java.time.Duration.ofMinutes(2)))
                .toCompletableFuture().join().orElseThrow();
        assertEquals(NOW.plusSeconds(120), renewed.leaseUntil());
        assertTrue(service.release(new ReleaseSuiteActivationRecoveryClaimCommand(
                operation.id(), claim.fencingToken())).toCompletableFuture().join());
    }

    @Test
    void liveClaimValidationRequiresExactOwnerTokenAndUnexpiredLease() {
        SuiteInstance instance = suite();
        SuiteActivationOperation operation = operation(instance);
        MemoryOperations operations = new MemoryOperations(operation);
        SuiteActivationRecoveryLeaseService service = service(instance, operations,
                (actor, suite) -> CompletableFuture.completedFuture(null));
        SuiteActivationRecoveryClaim claim = service.claim(new ClaimSuiteActivationRecoveryCommand(
                operation.id(), java.time.Duration.ofSeconds(30))).toCompletableFuture().join().orElseThrow();

        assertTrue(service.hasAuthorizedLiveClaim(operation.id(), claim.fencingToken())
                .toCompletableFuture().join());
        assertFalse(service.hasAuthorizedLiveClaim(operation.id(), UUID.randomUUID())
                .toCompletableFuture().join());
        assertTrue(service.release(new ReleaseSuiteActivationRecoveryClaimCommand(
                operation.id(), claim.fencingToken())).toCompletableFuture().join());
        assertFalse(service.hasAuthorizedLiveClaim(operation.id(), claim.fencingToken())
                .toCompletableFuture().join());
    }

    @Test
    void rejectsLeaseDurationsOutsideOperationalBounds() {
        assertThrows(IllegalArgumentException.class, () -> new ClaimSuiteActivationRecoveryCommand(
                UUID.randomUUID(), java.time.Duration.ofSeconds(14)));
        assertThrows(IllegalArgumentException.class, () -> new ClaimSuiteActivationRecoveryCommand(
                UUID.randomUUID(), java.time.Duration.ofMinutes(6)));
    }

    private static SuiteActivationRecoveryLeaseService service(SuiteInstance instance,
            MemoryOperations operations, SuiteActivationAuthorizationPort authorization) {
        return new SuiteActivationRecoveryLeaseService(
                () -> new SuiteActivationActor(TENANT, "verified-operator", "corr"),
                operations,
                new SuiteInstanceRepository() {
                    @Override public CompletionStage<Optional<SuiteInstance>> find(
                            TenantId tenant, SuiteInstanceId id) {
                        return CompletableFuture.completedFuture(
                                tenant.equals(TENANT) && id.equals(instance.id())
                                        ? Optional.of(instance) : Optional.empty());
                    }
                    @Override public CompletionStage<SuiteInstance> create(SuiteInstance value) {
                        throw new UnsupportedOperationException();
                    }
                    @Override public CompletionStage<SuiteInstance> save(SuiteInstance value, long revision) {
                        throw new UnsupportedOperationException();
                    }
                },
                authorization, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static SuiteActivationOperation operation(SuiteInstance instance) {
        return SuiteActivationOperation.start(UUID.randomUUID(), TENANT, instance.id(),
                "a".repeat(64), "saas",
                List.of(new ResolvedSuiteApplication("numou.analytics", "1.2.0")), NOW);
    }

    private static SuiteInstance suite() {
        SuiteApplicationReference app = new SuiteApplicationReference("numou.analytics", "^1.0.0");
        SuiteSelectionSnapshot selection = new SuiteSelectionSnapshot(1,
                List.of(new SelectedSuiteApplication(app, true)), NOW);
        SuiteConfigurationRevision configuration = new SuiteConfigurationRevision(
                1, "suite-config/v1", "sha256:abc", "config://tenant/suite/1", NOW);
        return new SuiteInstance(TENANT, SuiteInstanceId.generate(), SuiteId.generate(),
                SuiteVersion.of("1.0.0"), SuiteLifecycleStatus.READY, 1, selection, configuration,
                List.of(), NOW, NOW);
    }

    private static final class MemoryOperations implements SuiteActivationOperationRepository {
        private final SuiteActivationOperation operation;
        private SuiteActivationRecoveryClaim claim;
        private MemoryOperations(SuiteActivationOperation operation) { this.operation = operation; }

        @Override public CompletionStage<CreateResult> createIfAbsent(SuiteActivationOperation value) {
            throw new UnsupportedOperationException();
        }
        @Override public CompletionStage<SuiteActivationOperation> save(SuiteActivationOperation value, long revision) {
            throw new UnsupportedOperationException();
        }
        @Override public CompletionStage<Optional<SuiteActivationOperation>> find(TenantId tenant, UUID id) {
            return CompletableFuture.completedFuture(tenant.equals(operation.tenantId()) && id.equals(operation.id())
                    ? Optional.of(operation) : Optional.empty());
        }
        @Override public CompletionStage<List<SuiteActivationOperation>> findRecoverable(
                TenantId tenant, Instant before, int limit) { throw new UnsupportedOperationException(); }
        @Override public CompletionStage<Optional<SuiteActivationRecoveryClaim>> claimRecoverable(
                TenantId tenant, UUID id, String owner, UUID token, Instant now, Instant until) {
            if (claim != null && claim.leaseUntil().isAfter(now)) return CompletableFuture.completedFuture(Optional.empty());
            claim = new SuiteActivationRecoveryClaim(tenant, id, owner, token, until);
            return CompletableFuture.completedFuture(Optional.of(claim));
        }
        @Override public CompletionStage<Boolean> hasLiveClaim(
                TenantId tenant, UUID id, String owner, UUID token, Instant now) {
            return CompletableFuture.completedFuture(claim != null
                    && claim.tenantId().equals(tenant) && claim.operationId().equals(id)
                    && claim.ownerId().equals(owner) && claim.fencingToken().equals(token)
                    && claim.leaseUntil().isAfter(now));
        }
        @Override public CompletionStage<Optional<SuiteActivationRecoveryClaim>> renewClaim(
                TenantId tenant, UUID id, String owner, UUID token, Instant now, Instant until) {
            if (claim == null || !claim.tenantId().equals(tenant) || !claim.operationId().equals(id)
                    || !claim.ownerId().equals(owner) || !claim.fencingToken().equals(token)
                    || !claim.leaseUntil().isAfter(now)) return CompletableFuture.completedFuture(Optional.empty());
            claim = new SuiteActivationRecoveryClaim(tenant, id, owner, token, until);
            return CompletableFuture.completedFuture(Optional.of(claim));
        }
        @Override public CompletionStage<Boolean> releaseClaim(
                TenantId tenant, UUID id, String owner, UUID token, Instant now) {
            if (claim == null || !claim.tenantId().equals(tenant) || !claim.operationId().equals(id)
                    || !claim.ownerId().equals(owner) || !claim.fencingToken().equals(token)
                    || !claim.leaseUntil().isAfter(now)) return CompletableFuture.completedFuture(false);
            claim = null;
            return CompletableFuture.completedFuture(true);
        }
    }
}
