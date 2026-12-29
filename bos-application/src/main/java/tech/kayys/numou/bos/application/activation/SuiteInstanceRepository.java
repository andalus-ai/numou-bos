package tech.kayys.numou.bos.application.activation;

import tech.kayys.numou.bos.domain.identity.SuiteInstanceId;
import tech.kayys.numou.bos.domain.model.SuiteInstance;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.util.Optional;
import java.util.concurrent.CompletionStage;

/** Tenant-scoped suite persistence with optimistic revision checks. */
public interface SuiteInstanceRepository {
    CompletionStage<Optional<SuiteInstance>> find(TenantId tenantId, SuiteInstanceId id);

    /** Inserts a new aggregate and its immutable selection/configuration snapshot; never overwrites. */
    CompletionStage<SuiteInstance> create(SuiteInstance instance);

    /** Updates an existing aggregate only when its persisted revision matches expectedRevision. */
    CompletionStage<SuiteInstance> save(SuiteInstance instance, long expectedRevision);
}
