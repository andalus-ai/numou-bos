package tech.kayys.numou.bos.application.activation;

import tech.kayys.numou.bos.domain.model.SuiteInstance;
import java.util.concurrent.CompletionStage;

/** Validates opaque configuration revision against the authoritative schema registry. */
@FunctionalInterface
public interface SuiteConfigurationValidationPort {
    CompletionStage<Void> validate(SuiteInstance instance);
}
