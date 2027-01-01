package tech.kayys.numou.bos.application.activation;

import tech.kayys.numou.bos.domain.model.SuiteActivationOperation;
import tech.kayys.numou.bos.domain.model.SuiteActivationOperationStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * Authorized application boundary for acquiring, renewing and releasing recovery leases.
 * Tenant and owner identity are derived from verified actor context, never request fields.
 */
public final class SuiteActivationRecoveryLeaseService implements SuiteActivationRecoveryClaimValidator, SuiteActivationRecoveryClaimManager {
    private final SuiteActivationActorProvider actors;
    private final SuiteActivationOperationRepository operations;
    private final SuiteInstanceRepository instances;
    private final SuiteActivationAuthorizationPort authorization;
    private final Clock clock;

    public SuiteActivationRecoveryLeaseService(SuiteActivationActorProvider actors,
            SuiteActivationOperationRepository operations, SuiteInstanceRepository instances,
            SuiteActivationAuthorizationPort authorization, Clock clock) {
        this.actors = Objects.requireNonNull(actors);
        this.operations = Objects.requireNonNull(operations);
        this.instances = Objects.requireNonNull(instances);
        this.authorization = Objects.requireNonNull(authorization);
        this.clock = Objects.requireNonNull(clock);
    }

    public CompletionStage<Optional<SuiteActivationRecoveryClaim>> claim(
            ClaimSuiteActivationRecoveryCommand command) {
        Objects.requireNonNull(command);
        SuiteActivationActor actor = Objects.requireNonNull(actors.currentActor(), "verified actor context");
        return authorizedOperation(actor, command.operationId()).thenCompose(operation -> {
            if (!recoverable(operation.status()))
                return CompletableFuture.completedFuture(Optional.empty());
            Instant now = clock.instant();
            return operations.claimRecoverable(actor.tenantId(), operation.id(), actor.actorId(),
                    UUID.randomUUID(), now, now.plus(command.leaseDuration()));
        });
    }

    public CompletionStage<Optional<SuiteActivationRecoveryClaim>> renew(
            RenewSuiteActivationRecoveryClaimCommand command) {
        Objects.requireNonNull(command);
        SuiteActivationActor actor = Objects.requireNonNull(actors.currentActor(), "verified actor context");
        return authorizedOperation(actor, command.operationId()).thenCompose(operation -> {
            if (!recoverable(operation.status()))
                return CompletableFuture.completedFuture(Optional.empty());
            Instant now = clock.instant();
            return operations.renewClaim(actor.tenantId(), operation.id(), actor.actorId(),
                    command.fencingToken(), now, now.plus(command.leaseDuration()));
        });
    }

    public CompletionStage<Boolean> release(ReleaseSuiteActivationRecoveryClaimCommand command) {
        Objects.requireNonNull(command);
        SuiteActivationActor actor = Objects.requireNonNull(actors.currentActor(), "verified actor context");
        return authorizedOperation(actor, command.operationId()).thenCompose(operation ->
                operations.releaseClaim(actor.tenantId(), operation.id(), actor.actorId(),
                        command.fencingToken(), clock.instant()));
    }

    /**
     * Revalidates authorization and the exact live lease immediately before recovery dispatch.
     * This is an entry-point guard, not a distributed execution fence: Core idempotency remains
     * the duplicate-request safeguard if a lease expires after this check.
     */
    @Override
    public CompletionStage<Boolean> hasAuthorizedLiveClaim(UUID operationId, UUID fencingToken) {
        Objects.requireNonNull(operationId, "operationId");
        Objects.requireNonNull(fencingToken, "fencingToken");
        SuiteActivationActor actor = Objects.requireNonNull(actors.currentActor(), "verified actor context");
        return authorizedOperation(actor, operationId).thenCompose(operation -> {
            if (!recoverable(operation.status())) return CompletableFuture.completedFuture(false);
            return operations.hasLiveClaim(actor.tenantId(), operationId, actor.actorId(),
                    fencingToken, clock.instant());
        });
    }

    private CompletionStage<SuiteActivationOperation> authorizedOperation(
            SuiteActivationActor actor, UUID operationId) {
        return operations.find(actor.tenantId(), operationId).thenCompose(found -> {
            if (found.isEmpty()) return CompletableFuture.failedFuture(
                    new IllegalArgumentException("activation operation was not found in the current tenant"));
            SuiteActivationOperation operation = found.get();
            return instances.find(actor.tenantId(), operation.suiteInstanceId()).thenCompose(instance -> {
                if (instance.isEmpty()) return CompletableFuture.failedFuture(
                        new IllegalStateException("activation suite instance no longer exists"));
                return authorization.requireCanActivate(actor, instance.get()).thenApply(ignored -> operation);
            });
        });
    }

    private static boolean recoverable(SuiteActivationOperationStatus status) {
        return status == SuiteActivationOperationStatus.REQUESTED
                || status == SuiteActivationOperationStatus.INSTALLING
                || status == SuiteActivationOperationStatus.WAITING_FOR_ENABLEMENT;
    }
}
