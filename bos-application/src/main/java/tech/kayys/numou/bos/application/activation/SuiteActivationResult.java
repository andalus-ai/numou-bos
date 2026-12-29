package tech.kayys.numou.bos.application.activation;

import tech.kayys.numou.bos.domain.model.SuiteActivationOperation;
import tech.kayys.numou.bos.domain.model.SuiteInstance;
import java.util.Objects;

public record SuiteActivationResult(Outcome outcome, SuiteInstance instance, SuiteActivationOperation operation) {
    public enum Outcome { ACTIVE, PENDING_INSTALLATIONS, REPLAYED }
    public SuiteActivationResult {
        Objects.requireNonNull(outcome); Objects.requireNonNull(instance); Objects.requireNonNull(operation);
    }
}
