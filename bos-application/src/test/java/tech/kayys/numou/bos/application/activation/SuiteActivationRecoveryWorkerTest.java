package tech.kayys.numou.bos.application.activation;

import org.junit.jupiter.api.Test;
import tech.kayys.numou.bos.domain.identity.SuiteId;
import tech.kayys.numou.bos.domain.identity.SuiteInstanceId;
import tech.kayys.numou.bos.domain.model.*;
import tech.kayys.numou.foundation.domain.tenant.TenantId;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.*;

class SuiteActivationRecoveryWorkerTest {
    private static final Instant NOW = Instant.parse("2026-12-31T00:00:00Z");
    private static final TenantId TENANT = TenantId.of(UUID.fromString("c0b1c2d3-e4f5-4678-9012-3456789abcde"));

    @Test
    void claimsDispatchesAndReleasesInOrderForBoundedBatch() {
        SuiteActivationOperation operation = operation();
        SuiteActivationRecoveryClaim claim = claim(operation);
        List<String> events = new ArrayList<>();
        SuiteActivationResult expected = result(operation);
        SuiteActivationRecoveryWorker worker = worker(List.of(operation), claim, events,
                command -> {
                    events.add("recover");
                    assertEquals(operation.id(), command.operationId());
                    assertEquals(claim.fencingToken(), command.fencingToken());
                    return CompletableFuture.completedFuture(expected);
                }, true);

        List<SuiteActivationRecoveryAttempt> attempts = worker.run(command()).toCompletableFuture().join();

        assertEquals(List.of("discover", "claim", "validate", "recover", "release"), events);
        assertEquals(1, attempts.size());
        assertEquals(SuiteActivationRecoveryAttempt.Status.RECOVERED, attempts.getFirst().status());
        assertSame(expected, attempts.getFirst().result().orElseThrow());
    }

    @Test
    void unavailableClaimSkipsOperationWithoutDispatchOrRelease() {
        SuiteActivationOperation operation = operation();
        List<String> events = new ArrayList<>();
        SuiteActivationRecoveryWorker worker = worker(List.of(operation), null, events,
                command -> {
                    events.add("recover");
                    return CompletableFuture.completedFuture(result(operation));
                }, true);

        List<SuiteActivationRecoveryAttempt> attempts = worker.run(command()).toCompletableFuture().join();

        assertEquals(List.of("discover", "claim"), events);
        assertEquals(SuiteActivationRecoveryAttempt.Status.CLAIMED_BY_ANOTHER_WORKER, attempts.getFirst().status());
    }

    @Test
    void recoveryFailureStillReleasesClaimAndReturnsFailureOutcome() {
        SuiteActivationOperation operation = operation();
        SuiteActivationRecoveryClaim claim = claim(operation);
        List<String> events = new ArrayList<>();
        SuiteActivationRecoveryWorker worker = worker(List.of(operation), claim, events,
                command -> {
                    events.add("recover");
                    return CompletableFuture.failedFuture(new IllegalStateException("Core unavailable"));
                }, true);

        List<SuiteActivationRecoveryAttempt> attempts = worker.run(command()).toCompletableFuture().join();

        assertEquals(List.of("discover", "claim", "validate", "recover", "release"), events);
        assertEquals(SuiteActivationRecoveryAttempt.Status.FAILED, attempts.getFirst().status());
        assertEquals("Core unavailable", attempts.getFirst().failure().orElseThrow());
    }

    @Test
    void releaseFailureIsReportedSeparatelyFromRecoveryOutcome() {
        SuiteActivationOperation operation = operation();
        SuiteActivationRecoveryClaim claim = claim(operation);
        List<String> events = new ArrayList<>();
        SuiteActivationRecoveryWorker worker = worker(List.of(operation), claim, events,
                command -> CompletableFuture.completedFuture(result(operation)), false);

        List<SuiteActivationRecoveryAttempt> attempts = worker.run(command()).toCompletableFuture().join();

        assertEquals(SuiteActivationRecoveryAttempt.Status.RELEASE_FAILED, attempts.getFirst().status());
        assertTrue(attempts.getFirst().failure().orElseThrow().contains("not released"));
    }

    @Test
    void invalidBatchBoundsAreRejected() {
        assertThrows(IllegalArgumentException.class, () ->
                new RunSuiteActivationRecoveryBatchCommand(NOW, 0, java.time.Duration.ofSeconds(30)));
        assertThrows(IllegalArgumentException.class, () ->
                new RunSuiteActivationRecoveryBatchCommand(NOW, 201, java.time.Duration.ofSeconds(30)));
    }

    private static SuiteActivationRecoveryWorker worker(List<SuiteActivationOperation> operations,
            SuiteActivationRecoveryClaim claim, List<String> events,
            SuiteActivationRecoveryCoordinator coordinator, boolean releaseSucceeds) {
        RecoverableSuiteActivationDiscovery discovery = (cutoff, limit) -> {
            events.add("discover");
            assertEquals(NOW, cutoff);
            assertEquals(10, limit);
            return CompletableFuture.completedFuture(operations);
        };
        SuiteActivationRecoveryClaimManager manager = new SuiteActivationRecoveryClaimManager() {
            @Override public CompletableFuture<Optional<SuiteActivationRecoveryClaim>> claim(
                    ClaimSuiteActivationRecoveryCommand command) {
                events.add("claim");
                assertEquals(operations.getFirst().id(), command.operationId());
                assertEquals(java.time.Duration.ofSeconds(30), command.leaseDuration());
                return CompletableFuture.completedFuture(Optional.ofNullable(claim));
            }
            @Override public CompletableFuture<Boolean> release(ReleaseSuiteActivationRecoveryClaimCommand command) {
                events.add("release");
                assertEquals(operations.getFirst().id(), command.operationId());
                assertEquals(claim.fencingToken(), command.fencingToken());
                return CompletableFuture.completedFuture(releaseSucceeds);
            }
        };
        ClaimedSuiteActivationRecoveryService guarded = new ClaimedSuiteActivationRecoveryService(
                (id, token) -> {
                    events.add("validate");
                    assertEquals(operations.getFirst().id(), id);
                    assertEquals(claim.fencingToken(), token);
                    return CompletableFuture.completedFuture(true);
                }, coordinator);
        return new SuiteActivationRecoveryWorker(discovery, manager, guarded);
    }

    private static RunSuiteActivationRecoveryBatchCommand command() {
        return new RunSuiteActivationRecoveryBatchCommand(NOW, 10, java.time.Duration.ofSeconds(30));
    }

    private static SuiteActivationOperation operation() {
        return SuiteActivationOperation.start(UUID.randomUUID(), TENANT, SuiteInstanceId.generate(),
                "a".repeat(64), "saas",
                List.of(new ResolvedSuiteApplication("numou.analytics", "1.2.0")), NOW);
    }

    private static SuiteActivationRecoveryClaim claim(SuiteActivationOperation operation) {
        return new SuiteActivationRecoveryClaim(TENANT, operation.id(), "worker-1", UUID.randomUUID(),
                NOW.plusSeconds(30));
    }

    private static SuiteActivationResult result(SuiteActivationOperation operation) {
        SuiteApplicationReference app = new SuiteApplicationReference("numou.analytics", "^1.0.0");
        SuiteSelectionSnapshot selection = new SuiteSelectionSnapshot(1,
                List.of(new SelectedSuiteApplication(app, true)), NOW);
        SuiteConfigurationRevision configuration = new SuiteConfigurationRevision(
                1, "suite-config/v1", "sha256:abc", "config://tenant/suite/1", NOW);
        SuiteInstance instance = new SuiteInstance(TENANT, operation.suiteInstanceId(), SuiteId.generate(),
                SuiteVersion.of("1.0.0"), SuiteLifecycleStatus.ACTIVATING, 2, selection, configuration,
                List.of(), NOW, NOW);
        return new SuiteActivationResult(SuiteActivationResult.Outcome.PENDING_INSTALLATIONS, instance, operation);
    }
}
