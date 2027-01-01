package tech.kayys.numou.bos.application.activation;

import tech.kayys.numou.bos.domain.model.SuiteActivationOperation;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;

/**
 * Bounded sequential recovery pass. The host schedules invocations; this service owns
 * per-operation claim, claim-enforced dispatch and release ordering.
 */
public final class SuiteActivationRecoveryWorker {
    private final RecoverableSuiteActivationDiscovery discovery;
    private final SuiteActivationRecoveryClaimManager claims;
    private final ClaimedSuiteActivationRecoveryService recovery;

    public SuiteActivationRecoveryWorker(RecoverableSuiteActivationDiscovery discovery,
            SuiteActivationRecoveryClaimManager claims, ClaimedSuiteActivationRecoveryService recovery) {
        this.discovery = Objects.requireNonNull(discovery);
        this.claims = Objects.requireNonNull(claims);
        this.recovery = Objects.requireNonNull(recovery);
    }

    public CompletionStage<List<SuiteActivationRecoveryAttempt>> run(
            RunSuiteActivationRecoveryBatchCommand command) {
        Objects.requireNonNull(command, "command");
        return discovery.findRecoverable(command.updatedBefore(), command.limit()).thenCompose(operations -> {
            CompletionStage<List<SuiteActivationRecoveryAttempt>> chain =
                    CompletableFuture.completedFuture(new ArrayList<>());
            for (SuiteActivationOperation operation : operations) {
                chain = chain.thenCompose(attempts -> process(operation, command)
                        .thenApply(attempt -> {
                            attempts.add(attempt);
                            return attempts;
                        }));
            }
            return chain.thenApply(List::copyOf);
        });
    }

    private CompletionStage<SuiteActivationRecoveryAttempt> process(
            SuiteActivationOperation operation, RunSuiteActivationRecoveryBatchCommand command) {
        return claims.claim(new ClaimSuiteActivationRecoveryCommand(operation.id(), command.leaseDuration()))
                .thenCompose(claim -> {
                    if (claim.isEmpty())
                        return CompletableFuture.completedFuture(SuiteActivationRecoveryAttempt.skipped(operation.id()));
                    SuiteActivationRecoveryClaim acquired = claim.get();
                    RecoverClaimedSuiteActivationCommand recoverCommand =
                            new RecoverClaimedSuiteActivationCommand(operation.id(), acquired.fencingToken());
                    return recovery.recover(recoverCommand)
                            .handle((result, recoveryFailure) -> new RecoveryCompletion(result, unwrap(recoveryFailure)))
                            .thenCompose(completion -> claims.release(new ReleaseSuiteActivationRecoveryClaimCommand(
                                    operation.id(), acquired.fencingToken()))
                                    .handle((released, releaseFailure) -> attempt(operation.id(), completion,
                                            Boolean.TRUE.equals(released), unwrap(releaseFailure))));
                });
    }

    private static SuiteActivationRecoveryAttempt attempt(
            java.util.UUID operationId, RecoveryCompletion completion, boolean released, Throwable releaseFailure) {
        if (!released) {
            String reason = releaseFailure == null ? "recovery lease was not released" : message(releaseFailure);
            if (completion.failure() != null) reason += "; recovery failed: " + message(completion.failure());
            return new SuiteActivationRecoveryAttempt(operationId,
                    SuiteActivationRecoveryAttempt.Status.RELEASE_FAILED,
                    Optional.ofNullable(completion.result()), Optional.of(reason));
        }
        if (completion.failure() != null)
            return new SuiteActivationRecoveryAttempt(operationId, SuiteActivationRecoveryAttempt.Status.FAILED,
                    Optional.empty(), Optional.of(message(completion.failure())));
        return new SuiteActivationRecoveryAttempt(operationId, SuiteActivationRecoveryAttempt.Status.RECOVERED,
                Optional.of(completion.result()), Optional.empty());
    }

    private static Throwable unwrap(Throwable failure) {
        if (failure instanceof CompletionException && failure.getCause() != null) return failure.getCause();
        return failure;
    }

    private static String message(Throwable failure) {
        return failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
    }

    private record RecoveryCompletion(SuiteActivationResult result, Throwable failure) {}
}
