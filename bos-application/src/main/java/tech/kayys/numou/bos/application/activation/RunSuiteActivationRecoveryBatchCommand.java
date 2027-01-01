package tech.kayys.numou.bos.application.activation;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/** Explicit bounded worker invocation; scheduling remains the host's responsibility. */
public record RunSuiteActivationRecoveryBatchCommand(
        Instant updatedBefore, int limit, Duration leaseDuration) {
    public RunSuiteActivationRecoveryBatchCommand {
        Objects.requireNonNull(updatedBefore, "updatedBefore");
        if (limit < 1 || limit > 200)
            throw new IllegalArgumentException("recovery batch limit must be between 1 and 200");
        ClaimSuiteActivationRecoveryCommand.validateDuration(leaseDuration);
    }
}
