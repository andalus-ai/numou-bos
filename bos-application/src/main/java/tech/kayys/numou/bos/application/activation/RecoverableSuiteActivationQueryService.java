package tech.kayys.numou.bos.application.activation;

import java.util.Objects;
import java.util.concurrent.CompletionStage;

/** Discovers recoverable operations only within the verified actor's tenant. */
public final class RecoverableSuiteActivationQueryService implements RecoverableSuiteActivationDiscovery {
    private final SuiteActivationActorProvider actors;
    private final SuiteActivationOperationRepository operations;

    public RecoverableSuiteActivationQueryService(
            SuiteActivationActorProvider actors, SuiteActivationOperationRepository operations) {
        this.actors = Objects.requireNonNull(actors);
        this.operations = Objects.requireNonNull(operations);
    }

    public CompletionStage<java.util.List<tech.kayys.numou.bos.domain.model.SuiteActivationOperation>> findRecoverable(
            FindRecoverableSuiteActivationsCommand command) {
        Objects.requireNonNull(command, "command");
        SuiteActivationActor actor = Objects.requireNonNull(actors.currentActor(), "verified actor context");
        return operations.findRecoverable(actor.tenantId(), command.updatedBefore(), command.limit());
    }

    @Override
    public CompletionStage<java.util.List<tech.kayys.numou.bos.domain.model.SuiteActivationOperation>> findRecoverable(
            java.time.Instant updatedBefore, int limit) {
        return findRecoverable(new FindRecoverableSuiteActivationsCommand(updatedBefore, limit));
    }
}
