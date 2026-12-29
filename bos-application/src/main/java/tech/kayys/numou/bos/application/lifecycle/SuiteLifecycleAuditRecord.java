package tech.kayys.numou.bos.application.lifecycle;

import tech.kayys.numou.bos.domain.identity.SuiteInstanceId;
import tech.kayys.numou.bos.domain.model.SuiteLifecycleStatus;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Secret-free audit metadata committed atomically with the suite state transition. */
public record SuiteLifecycleAuditRecord(
        UUID commandId, TenantId tenantId, SuiteInstanceId suiteInstanceId,
        String actorId, String correlationId, SuiteLifecycleAction action,
        String commandFingerprint, long fromRevision, long toRevision, SuiteLifecycleStatus fromStatus,
        SuiteLifecycleStatus toStatus, long configurationRevision, Instant occurredAt) {
    public SuiteLifecycleAuditRecord {
        Objects.requireNonNull(commandId);
        Objects.requireNonNull(tenantId);
        Objects.requireNonNull(suiteInstanceId);
        if (actorId == null || actorId.isBlank()) throw new IllegalArgumentException("actorId is required");
        actorId = actorId.trim();
        correlationId = correlationId == null ? "" : correlationId.trim();
        Objects.requireNonNull(action);
        if (commandFingerprint == null || !commandFingerprint.matches("^[a-f0-9]{64}$"))
            throw new IllegalArgumentException("commandFingerprint must be lowercase SHA-256");
        if (fromRevision < 1 || toRevision <= fromRevision) throw new IllegalArgumentException("invalid revision range");
        Objects.requireNonNull(fromStatus);
        Objects.requireNonNull(toStatus);
        if (configurationRevision < 1) throw new IllegalArgumentException("configurationRevision must be positive");
        Objects.requireNonNull(occurredAt);
    }
}
