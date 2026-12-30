package tech.kayys.numou.bos.application.activation;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * Claim-enforced recovery entry point for operator/worker execution.
 * Claim validation is performed immediately before delegating to the durable,
 * idempotent recovery coordinator.
 */
public final class ClaimedSuiteActivationRecoveryService {
    private final SuiteActivationRecoveryClaimValidator leases;
    private final SuiteActivationRecoveryCoordinator activation;

    public ClaimedSuiteActivationRecoveryService(
            SuiteActivationRecoveryClaimValidator leases, SuiteActivationRecoveryCoordinator activation) {
        this.leases = Objects.requireNonNull(leases);
        this.activation = Objects.requireNonNull(activation);
    }

    public CompletionStage<SuiteActivationResult> recover(RecoverClaimedSuiteActivationCommand command) {
        Objects.requireNonNull(command, "command");
        return leases.hasAuthorizedLiveClaim(command.operationId(), command.fencingToken())
                .thenCompose(valid -> valid
                        ? activation.recover(new RecoverSuiteActivationCommand(command.operationId()))
                        : CompletableFuture.failedFuture(new SecurityException(
                                "a live recovery claim owned by the verified actor is required")));
    }
}
