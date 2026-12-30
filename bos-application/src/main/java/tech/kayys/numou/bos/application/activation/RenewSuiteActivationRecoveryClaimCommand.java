package tech.kayys.numou.bos.application.activation;

import java.time.Duration;
import java.util.Objects;
import java.util.UUID;

public record RenewSuiteActivationRecoveryClaimCommand(
        UUID operationId, UUID fencingToken, Duration leaseDuration) {
    public RenewSuiteActivationRecoveryClaimCommand {
        Objects.requireNonNull(operationId, "operationId");
        Objects.requireNonNull(fencingToken, "fencingToken");
        ClaimSuiteActivationRecoveryCommand.validateDuration(leaseDuration);
    }
}
