package tech.kayys.numou.bos.application.activation;

import tech.kayys.numou.bos.domain.model.SuiteActivationOperation;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletionStage;

/** Tenant-scoped bounded discovery of activation operations eligible for recovery. */
@FunctionalInterface
public interface RecoverableSuiteActivationDiscovery {
    CompletionStage<List<SuiteActivationOperation>> findRecoverable(Instant updatedBefore, int limit);
}
