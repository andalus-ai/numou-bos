package tech.kayys.numou.bos.application.activation;

import tech.kayys.numou.bos.domain.model.SuiteActivationOperation;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionStage;

/**
 * Durable operation store. createIfAbsent must atomically enforce uniqueness on
 * (tenantId, idempotencyKeyHash); save must compare expected revision.
 */
public interface SuiteActivationOperationRepository {
    CompletionStage<CreateResult> createIfAbsent(SuiteActivationOperation operation);
    CompletionStage<SuiteActivationOperation> save(SuiteActivationOperation operation, long expectedRevision);

    /** Tenant-scoped lookup; implementations must not reveal cross-tenant operation existence. */
    CompletionStage<Optional<SuiteActivationOperation>> find(TenantId tenantId, UUID operationId);

    record CreateResult(boolean created, SuiteActivationOperation operation) {
        public CreateResult {
            if (operation == null) throw new IllegalArgumentException("operation is required");
        }
    }
}
