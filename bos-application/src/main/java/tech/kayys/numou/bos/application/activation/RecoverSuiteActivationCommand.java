package tech.kayys.numou.bos.application.activation;

import java.util.Objects;
import java.util.UUID;

/** Requests an authorized operator/user recovery of one durable activation operation. */
public record RecoverSuiteActivationCommand(UUID operationId) {
    public RecoverSuiteActivationCommand {
        Objects.requireNonNull(operationId, "operationId");
    }
}
