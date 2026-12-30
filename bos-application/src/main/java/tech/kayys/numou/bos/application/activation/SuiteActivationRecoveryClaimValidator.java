package tech.kayys.numou.bos.application.activation;

import java.util.UUID;
import java.util.concurrent.CompletionStage;

/** Authorization-aware validation boundary for an operator's live recovery claim. */
@FunctionalInterface
public interface SuiteActivationRecoveryClaimValidator {
    CompletionStage<Boolean> hasAuthorizedLiveClaim(UUID operationId, UUID fencingToken);
}
