package tech.kayys.numou.bos.application.lifecycle;

import tech.kayys.numou.bos.domain.identity.SuiteInstanceId;
import tech.kayys.numou.bos.domain.model.SuiteConfigurationRevision;
import java.util.Objects;
import java.util.UUID;

/** Caller supplies an expected revision and stable command ID for safe retries. */
public record ManageSuiteCommand(UUID commandId, SuiteInstanceId suiteInstanceId, long expectedRevision,
                                 SuiteLifecycleAction action, SuiteConfigurationRevision configuration) {
    public ManageSuiteCommand {
        Objects.requireNonNull(commandId, "commandId");
        Objects.requireNonNull(suiteInstanceId, "suiteInstanceId");
        Objects.requireNonNull(action, "action");
        if (expectedRevision < 1) throw new IllegalArgumentException("expectedRevision must be positive");
        if ((action == SuiteLifecycleAction.UPDATE_CONFIGURATION) != (configuration != null))
            throw new IllegalArgumentException("configuration is required only for UPDATE_CONFIGURATION");
    }
}
