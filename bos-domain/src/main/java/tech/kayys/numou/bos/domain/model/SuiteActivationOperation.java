package tech.kayys.numou.bos.domain.model;

import tech.kayys.numou.bos.domain.identity.SuiteInstanceId;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Durable BOSS workflow record. It stores orchestration progress and opaque Core references,
 * never a duplicate Core installation aggregate or provisioning state.
 */
public record SuiteActivationOperation(UUID id, TenantId tenantId, SuiteInstanceId suiteInstanceId,
        String idempotencyKeyHash, String hostProfile, SuiteActivationOperationStatus status, long revision,
        List<ResolvedSuiteApplication> packages, List<CoreInstallationReference> installations,
        String failureCode, Instant createdAt, Instant updatedAt) {
    public SuiteActivationOperation {
        Objects.requireNonNull(id); Objects.requireNonNull(tenantId); Objects.requireNonNull(suiteInstanceId);
        if (idempotencyKeyHash == null || !idempotencyKeyHash.matches("^[a-f0-9]{64}$"))
            throw new IllegalArgumentException("idempotencyKeyHash must be lowercase SHA-256");
        if (hostProfile == null || hostProfile.isBlank()) throw new IllegalArgumentException("hostProfile is required");
        hostProfile = hostProfile.trim();
        Objects.requireNonNull(status);
        if (revision < 1) throw new IllegalArgumentException("revision must be positive");
        packages = List.copyOf(Objects.requireNonNull(packages));
        installations = List.copyOf(Objects.requireNonNull(installations));
        Objects.requireNonNull(createdAt); Objects.requireNonNull(updatedAt);
        if (updatedAt.isBefore(createdAt)) throw new IllegalArgumentException("updatedAt precedes createdAt");
        if (status == SuiteActivationOperationStatus.FAILED) {
            if (failureCode == null || failureCode.isBlank()) throw new IllegalArgumentException("failed operation requires failureCode");
        } else if (failureCode != null) throw new IllegalArgumentException("only failed operation may have failureCode");
        var ids = packages.stream().map(ResolvedSuiteApplication::applicationId).collect(java.util.stream.Collectors.toSet());
        if (ids.size() != packages.size()) throw new IllegalArgumentException("duplicate resolved application");
        var installed = installations.stream().map(CoreInstallationReference::applicationId).collect(java.util.stream.Collectors.toSet());
        if (installed.size() != installations.size() || !ids.containsAll(installed))
            throw new IllegalArgumentException("installation references must be unique selected applications");
    }

    public static SuiteActivationOperation start(UUID id, TenantId tenantId, SuiteInstanceId instanceId,
            String keyHash, String hostProfile, List<ResolvedSuiteApplication> packages, Instant at) {
        if (packages.isEmpty()) throw new IllegalArgumentException("activation requires at least one application");
        return new SuiteActivationOperation(id, tenantId, instanceId, keyHash,
                hostProfile, SuiteActivationOperationStatus.REQUESTED, 1, packages, List.of(), null, at, at);
    }

    public SuiteActivationOperation recordInstallation(CoreInstallationReference reference, Instant at) {
        Objects.requireNonNull(reference);
        var existing = installations.stream().filter(i -> i.applicationId().equals(reference.applicationId())).findFirst();
        if (existing.isPresent()) {
            if (existing.get().equals(reference)) return this;
            throw new IllegalStateException("conflicting installation reference for application");
        }
        if (packages.stream().noneMatch(p -> p.applicationId().equals(reference.applicationId())))
            throw new IllegalArgumentException("installation is not part of this activation");
        var next = new java.util.ArrayList<>(installations); next.add(reference);
        return copy(SuiteActivationOperationStatus.INSTALLING, next, null, at);
    }

    public SuiteActivationOperation waitingForEnablement(Instant at) {
        requireAllRequested();
        return copy(SuiteActivationOperationStatus.WAITING_FOR_ENABLEMENT, installations, null, at);
    }

    public SuiteActivationOperation activate(Instant at) {
        requireAllRequested();
        return copy(SuiteActivationOperationStatus.ACTIVE, installations, null, at);
    }

    public SuiteActivationOperation fail(String code, Instant at) {
        if (status == SuiteActivationOperationStatus.ACTIVE) throw new IllegalStateException("active operation cannot fail");
        if (code == null || !code.matches("^[A-Z][A-Z0-9_]{1,119}$"))
            throw new IllegalArgumentException("failure code must be stable uppercase identifier");
        return copy(SuiteActivationOperationStatus.FAILED, installations, code, at);
    }

    public SuiteActivationOperation retry(Instant at) {
        if (status != SuiteActivationOperationStatus.FAILED) throw new IllegalStateException("only failed operation can retry");
        return copy(installations.isEmpty() ? SuiteActivationOperationStatus.REQUESTED
                : SuiteActivationOperationStatus.INSTALLING, installations, null, at);
    }

    private void requireAllRequested() {
        if (installations.size() != packages.size()) throw new IllegalStateException("all Core installations must be requested");
    }
    private SuiteActivationOperation copy(SuiteActivationOperationStatus next, List<CoreInstallationReference> refs,
            String failure, Instant at) {
        Objects.requireNonNull(at);
        if (at.isBefore(updatedAt)) throw new IllegalArgumentException("time cannot move backwards");
        return new SuiteActivationOperation(id, tenantId, suiteInstanceId, idempotencyKeyHash, hostProfile, next,
                Math.addExact(revision, 1), packages, refs, failure, createdAt, at);
    }
}
