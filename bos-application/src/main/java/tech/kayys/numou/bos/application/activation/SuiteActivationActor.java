package tech.kayys.numou.bos.application.activation;

import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.util.Objects;

/** Verified identity context; tenant is resolved by the host, not accepted from the command. */
public record SuiteActivationActor(TenantId tenantId, String actorId, String correlationId) {
    public SuiteActivationActor {
        Objects.requireNonNull(tenantId);
        if (actorId == null || actorId.isBlank()) throw new IllegalArgumentException("actorId is required");
        actorId = actorId.trim();
        correlationId = correlationId == null ? "" : correlationId.trim();
    }
}
