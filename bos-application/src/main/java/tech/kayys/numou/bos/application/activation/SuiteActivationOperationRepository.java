package tech.kayys.numou.bos.application.activation;

import tech.kayys.numou.bos.domain.model.SuiteActivationOperation;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.time.Instant;
import java.util.List;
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

    /**
     * Returns at most {@code limit} non-terminal operations updated strictly before the cutoff.
     * Results are ordered oldest-first with stable creation-time and UUID tie-breakers.
     * Implementations must enforce tenant isolation and reject limits outside 1..200.
     */
    CompletionStage<List<SuiteActivationOperation>> findRecoverable(
            TenantId tenantId, Instant updatedBefore, int limit);

    /**
     * Atomically claims a non-terminal operation when no live lease exists.
     * A lease is expired at the exact instant {@code now} (leaseUntil <= now).
     */
    CompletionStage<Optional<SuiteActivationRecoveryClaim>> claimRecoverable(
            TenantId tenantId, UUID operationId, String ownerId, UUID fencingToken,
            Instant now, Instant leaseUntil);

    /** Checks a live claim for the exact tenant, owner and fencing token; terminal operations never qualify. */
    CompletionStage<Boolean> hasLiveClaim(
            TenantId tenantId, UUID operationId, String ownerId, UUID fencingToken, Instant now);

    /** Renews only a live lease held by the matching owner and fencing token. */
    CompletionStage<Optional<SuiteActivationRecoveryClaim>> renewClaim(
            TenantId tenantId, UUID operationId, String ownerId, UUID fencingToken,
            Instant now, Instant leaseUntil);

    /** Releases only a live lease held by the matching owner and fencing token. */
    CompletionStage<Boolean> releaseClaim(
            TenantId tenantId, UUID operationId, String ownerId, UUID fencingToken, Instant now);

    record CreateResult(boolean created, SuiteActivationOperation operation) {
        public CreateResult {
            if (operation == null) throw new IllegalArgumentException("operation is required");
        }
    }
}
