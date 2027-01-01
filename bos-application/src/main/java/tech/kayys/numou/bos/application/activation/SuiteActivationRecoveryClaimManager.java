package tech.kayys.numou.bos.application.activation;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionStage;

/** Authorized claim lifecycle used by recovery operators and workers. */
public interface SuiteActivationRecoveryClaimManager {
    CompletionStage<Optional<SuiteActivationRecoveryClaim>> claim(ClaimSuiteActivationRecoveryCommand command);
    CompletionStage<Boolean> release(ReleaseSuiteActivationRecoveryClaimCommand command);
}
