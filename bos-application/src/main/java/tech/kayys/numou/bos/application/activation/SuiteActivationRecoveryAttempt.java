package tech.kayys.numou.bos.application.activation;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Per-operation outcome from one bounded worker pass. */
public record SuiteActivationRecoveryAttempt(
        UUID operationId, Status status, Optional<SuiteActivationResult> result, Optional<String> failure) {
    public enum Status { RECOVERED, CLAIMED_BY_ANOTHER_WORKER, FAILED, RELEASE_FAILED }

    public SuiteActivationRecoveryAttempt {
        Objects.requireNonNull(operationId, "operationId");
        Objects.requireNonNull(status, "status");
        result = Objects.requireNonNull(result, "result");
        failure = Objects.requireNonNull(failure, "failure");
    }

    public static SuiteActivationRecoveryAttempt skipped(UUID id) {
        return new SuiteActivationRecoveryAttempt(id, Status.CLAIMED_BY_ANOTHER_WORKER, Optional.empty(), Optional.empty());
    }
}
