package tech.kayys.numou.bos.application.activation;

import java.time.Instant;
import java.util.Objects;

/** Bounded discovery request; cutoff is exclusive in the repository contract. */
public record FindRecoverableSuiteActivationsCommand(Instant updatedBefore, int limit) {
    public FindRecoverableSuiteActivationsCommand {
        Objects.requireNonNull(updatedBefore, "updatedBefore");
        if (limit < 1 || limit > 200)
            throw new IllegalArgumentException("recovery discovery limit must be between 1 and 200");
    }
}
