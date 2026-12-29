package tech.kayys.numou.bos.application.activation;

import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Operational lease for coordinating recovery; it is not activation business state. */
public record SuiteActivationRecoveryClaim(
        TenantId tenantId, UUID operationId, String ownerId, UUID fencingToken, Instant leaseUntil) {
    public SuiteActivationRecoveryClaim {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(operationId, "operationId");
        if (ownerId == null || ownerId.isBlank()) throw new IllegalArgumentException("ownerId is required");
        ownerId = ownerId.trim();
        Objects.requireNonNull(fencingToken, "fencingToken");
        Objects.requireNonNull(leaseUntil, "leaseUntil");
    }
}
