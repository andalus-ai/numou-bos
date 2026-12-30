package tech.kayys.numou.bos.application.activation;

import java.util.concurrent.CompletionStage;

/** Trusted durable activation recovery coordinator invoked after claim validation. */
@FunctionalInterface
public interface SuiteActivationRecoveryCoordinator {
    CompletionStage<SuiteActivationResult> recover(RecoverSuiteActivationCommand command);
}
