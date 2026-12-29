package tech.kayys.numou.bos.application.activation;

import tech.kayys.numou.bos.domain.identity.SuiteInstanceId;
import tech.kayys.numou.bos.domain.model.SuiteInstance;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.util.Optional;
import java.util.concurrent.CompletionStage;

/** Tenant-scoped suite persistence with optimistic revision checks. */
public interface SuiteInstanceRepository {
    CompletionStage<Optional<SuiteInstance>> find(TenantId tenantId, SuiteInstanceId id);
    CompletionStage<SuiteInstance> save(SuiteInstance instance, long expectedRevision);
}
