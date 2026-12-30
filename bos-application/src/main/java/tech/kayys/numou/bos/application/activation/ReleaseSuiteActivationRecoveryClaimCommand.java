package tech.kayys.numou.bos.application.activation;

import java.util.Objects;
import java.util.UUID;

public record ReleaseSuiteActivationRecoveryClaimCommand(UUID operationId, UUID fencingToken) {
    public ReleaseSuiteActivationRecoveryClaimCommand {
        Objects.requireNonNull(operationId, "operationId");
        Objects.requireNonNull(fencingToken, "fencingToken");
    }
}
