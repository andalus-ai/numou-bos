package tech.kayys.numou.bos.application.lifecycle;

import tech.kayys.numou.bos.domain.model.SuiteInstance;
import java.util.Objects;

/** The persisted result; replay returns the original result for the command ID. */
public record SuiteLifecycleSaveResult(SuiteInstance instance, boolean replayed) {
    public SuiteLifecycleSaveResult { Objects.requireNonNull(instance); }
}
