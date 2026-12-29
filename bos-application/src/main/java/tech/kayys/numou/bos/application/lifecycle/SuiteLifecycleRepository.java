package tech.kayys.numou.bos.application.lifecycle;

import tech.kayys.numou.bos.application.activation.SuiteInstanceRepository;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionStage;

/**
 * Lifecycle persistence extends the canonical tenant-scoped suite repository.
 * Implementations atomically compare the expected revision, persist the new
 * instance and append the audit record. Command IDs are unique per tenant;
 * replay with an identical command returns its original result, while reuse
 * with a different payload must fail.
 */
public interface SuiteLifecycleRepository extends SuiteInstanceRepository {
    CompletionStage<Optional<SuiteLifecycleSaveResult>> findReplay(
            TenantId tenantId, ManageSuiteCommand command);

    CompletionStage<SuiteLifecycleSaveResult> saveWithAudit(
            tech.kayys.numou.bos.domain.model.SuiteInstance instance,
            long expectedRevision, SuiteLifecycleAuditRecord auditRecord);
}
