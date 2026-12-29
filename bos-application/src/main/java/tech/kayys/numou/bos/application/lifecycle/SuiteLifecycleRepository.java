package tech.kayys.numou.bos.application.lifecycle;

import tech.kayys.numou.bos.application.activation.SuiteInstanceRepository;

/**
 * Lifecycle persistence extends the canonical tenant-scoped suite repository.
 * Implementations must atomically compare the expected revision, persist the
 * new instance and append the audit record. commandId is unique per tenant;
 * replay with the same command and payload returns the original saved result,
 * while reuse with a different payload must fail.
 */
public interface SuiteLifecycleRepository extends SuiteInstanceRepository {
    java.util.concurrent.CompletionStage<SuiteLifecycleSaveResult> saveWithAudit(
            tech.kayys.numou.bos.domain.model.SuiteInstance instance,
            long expectedRevision, SuiteLifecycleAuditRecord auditRecord);
}
