package tech.kayys.numou.bos.application.activation;

import java.util.Objects;
import java.util.UUID;

/** Recovery request bound to the caller's currently held fencing token. */
public record RecoverClaimedSuiteActivationCommand(UUID operationId, UUID fencingToken) {
    public RecoverClaimedSuiteActivationCommand {
        Objects.requireNonNull(operationId, "operationId");
        Objects.requireNonNull(fencingToken, "fencingToken");
    }
}
