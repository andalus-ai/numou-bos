package tech.kayys.numou.bos.application.activation;

import java.time.Duration;
import java.util.Objects;
import java.util.UUID;

/** Requests a bounded operational lease; identity is always taken from verified host context. */
public record ClaimSuiteActivationRecoveryCommand(UUID operationId, Duration leaseDuration) {
    public ClaimSuiteActivationRecoveryCommand {
        Objects.requireNonNull(operationId, "operationId");
        validateDuration(leaseDuration);
    }
    static void validateDuration(Duration duration) {
        Objects.requireNonNull(duration, "leaseDuration");
        if (duration.compareTo(Duration.ofSeconds(15)) < 0
                || duration.compareTo(Duration.ofMinutes(5)) > 0)
            throw new IllegalArgumentException("recovery lease must be between 15 seconds and 5 minutes");
    }
}
