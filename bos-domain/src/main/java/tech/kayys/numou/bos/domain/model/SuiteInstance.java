package tech.kayys.numou.bos.domain.model;

import tech.kayys.numou.bos.domain.identity.SuiteId;
import tech.kayys.numou.bos.domain.identity.SuiteInstanceId;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Tenant-scoped adoption of one immutable suite version. Installation IDs are
 * references only; Core remains authoritative for installation lifecycle.
 */
public record SuiteInstance(
        TenantId tenantId,
        SuiteInstanceId id,
        SuiteId suiteId,
        SuiteVersion suiteVersion,
        SuiteLifecycleStatus status,
        long revision,
        SuiteSelectionSnapshot selection,
        SuiteConfigurationRevision configuration,
        List<CoreInstallationReference> installations,
        Instant createdAt,
        Instant updatedAt) {

    public SuiteInstance {
        Objects.requireNonNull(tenantId, "tenantId cannot be null");
        Objects.requireNonNull(id, "id cannot be null");
        Objects.requireNonNull(suiteId, "suiteId cannot be null");
        Objects.requireNonNull(suiteVersion, "suiteVersion cannot be null");
        Objects.requireNonNull(status, "status cannot be null");
        if (revision < 1) throw new IllegalArgumentException("revision must be at least 1");
        Objects.requireNonNull(selection, "selection cannot be null");
        Objects.requireNonNull(configuration, "configuration cannot be null");
        installations = List.copyOf(Objects.requireNonNull(installations, "installations cannot be null"));
        Objects.requireNonNull(createdAt, "createdAt cannot be null");
        Objects.requireNonNull(updatedAt, "updatedAt cannot be null");
        if (updatedAt.isBefore(createdAt)) throw new IllegalArgumentException("updatedAt cannot precede createdAt");
        if (configuration.createdAt().isAfter(updatedAt)) throw new IllegalArgumentException("configuration cannot be newer than the suite instance");
        Set<String> selected = selection.applications().stream()
                .map(a -> a.reference().applicationId()).collect(java.util.stream.Collectors.toSet());
        Set<String> installed = new HashSet<>();
        for (var ref : installations) {
            Objects.requireNonNull(ref, "installation reference cannot be null");
            if (!selected.contains(ref.applicationId())) throw new IllegalArgumentException("installation does not belong to selected suite application");
            if (!installed.add(ref.applicationId())) throw new IllegalArgumentException("duplicate Core installation reference for application");
        }
    }

    public static SuiteInstance draft(TenantId tenantId, SuiteInstanceId id, SuiteId suiteId,
                                      SuiteVersion version, SuiteSelectionSnapshot selection,
                                      SuiteConfigurationRevision configuration, Instant at) {
        Objects.requireNonNull(at, "at cannot be null");
        return new SuiteInstance(tenantId, id, suiteId, version, SuiteLifecycleStatus.DRAFT,
                1, selection, configuration, List.of(), at, at);
    }

    public SuiteInstance beginValidation(Instant at) {
        requireStatus(SuiteLifecycleStatus.DRAFT);
        return copy(SuiteLifecycleStatus.VALIDATING, selection, configuration, installations, at);
    }

    public SuiteInstance markReady(Instant at) {
        requireStatus(SuiteLifecycleStatus.VALIDATING);
        return copy(SuiteLifecycleStatus.READY, selection, configuration, installations, at);
    }

    public SuiteInstance beginActivation(Instant at) {
        requireStatus(SuiteLifecycleStatus.READY);
        return copy(SuiteLifecycleStatus.ACTIVATING, selection, configuration, installations, at);
    }

    /** Records an opaque Core installation identity after the Core request is accepted. */
    public SuiteInstance recordInstallation(CoreInstallationReference reference, Instant at) {
        if (status != SuiteLifecycleStatus.ACTIVATING && status != SuiteLifecycleStatus.FAILED) {
            throw new IllegalStateException("installation references can be recorded only during activation or recovery");
        }
        Objects.requireNonNull(reference, "reference cannot be null");
        var existing = installations.stream()
                .filter(value -> value.applicationId().equals(reference.applicationId())).findFirst();
        if (existing.isPresent()) {
            if (existing.get().equals(reference)) return this; // idempotent replay
            throw new IllegalStateException("a different Core installation is already referenced for this application");
        }
        return copy(status, selection, configuration, append(installations, reference), at);
    }

    /**
     * Marks the suite active only after the orchestration layer has independently
     * confirmed every selected application's Core installation is enabled.
     */
    public SuiteInstance activate(Instant at) {
        requireStatus(SuiteLifecycleStatus.ACTIVATING);
        ensureAllSelectedApplicationsReferenced();
        return copy(SuiteLifecycleStatus.ACTIVE, selection, configuration, installations, at);
    }

    public SuiteInstance suspend(Instant at) {
        if (status != SuiteLifecycleStatus.ACTIVE) throw new IllegalStateException("only active suites can be suspended");
        return copy(SuiteLifecycleStatus.SUSPENDED, selection, configuration, installations, at);
    }

    public SuiteInstance resume(Instant at) {
        requireStatus(SuiteLifecycleStatus.SUSPENDED);
        return copy(SuiteLifecycleStatus.ACTIVE, selection, configuration, installations, at);
    }

    public SuiteInstance requestUpgrade(Instant at) {
        if (status != SuiteLifecycleStatus.ACTIVE && status != SuiteLifecycleStatus.SUSPENDED) {
            throw new IllegalStateException("only active or suspended suites can request an upgrade");
        }
        return copy(SuiteLifecycleStatus.UPGRADE_PENDING, selection, configuration, installations, at);
    }

    public SuiteInstance fail(Instant at) {
        if (status != SuiteLifecycleStatus.VALIDATING && status != SuiteLifecycleStatus.ACTIVATING
                && status != SuiteLifecycleStatus.UPGRADE_PENDING && status != SuiteLifecycleStatus.ARCHIVING) {
            throw new IllegalStateException("current suite state cannot fail");
        }
        return copy(SuiteLifecycleStatus.FAILED, selection, configuration, installations, at);
    }

    public SuiteInstance retry(Instant at) {
        requireStatus(SuiteLifecycleStatus.FAILED);
        return copy(SuiteLifecycleStatus.VALIDATING, selection, configuration, installations, at);
    }

    public SuiteInstance beginArchive(Instant at) {
        if (status != SuiteLifecycleStatus.DRAFT && status != SuiteLifecycleStatus.READY
                && status != SuiteLifecycleStatus.SUSPENDED && status != SuiteLifecycleStatus.FAILED) {
            throw new IllegalStateException("suite cannot be archived from its current state");
        }
        return copy(SuiteLifecycleStatus.ARCHIVING, selection, configuration, installations, at);
    }

    public SuiteInstance archive(Instant at) {
        requireStatus(SuiteLifecycleStatus.ARCHIVING);
        return copy(SuiteLifecycleStatus.ARCHIVED, selection, configuration, installations, at);
    }

    public SuiteInstance updateConfiguration(SuiteConfigurationRevision next, Instant at) {
        if (status == SuiteLifecycleStatus.ARCHIVED || status == SuiteLifecycleStatus.ARCHIVING) {
            throw new IllegalStateException("archived suite configuration cannot be changed");
        }
        Objects.requireNonNull(next, "next configuration cannot be null");
        if (next.revision() != configuration.revision() + 1) {
            throw new IllegalArgumentException("configuration revision must increase by exactly one");
        }
        if (next.createdAt().isAfter(at)) throw new IllegalArgumentException("configuration cannot be from the future");
        return copy(status, selection, next, installations, at);
    }

    private void ensureAllSelectedApplicationsReferenced() {
        Set<String> selected = selection.applications().stream()
                .map(a -> a.reference().applicationId()).collect(java.util.stream.Collectors.toSet());
        Set<String> referenced = installations.stream().map(CoreInstallationReference::applicationId)
                .collect(java.util.stream.Collectors.toSet());
        if (!referenced.containsAll(selected)) throw new IllegalStateException("all selected applications require Core installation references");
    }

    private SuiteInstance copy(SuiteLifecycleStatus nextStatus, SuiteSelectionSnapshot nextSelection,
                               SuiteConfigurationRevision nextConfiguration,
                               List<CoreInstallationReference> nextInstallations, Instant at) {
        requireTime(at);
        return new SuiteInstance(tenantId, id, suiteId, suiteVersion, nextStatus, Math.addExact(revision, 1),
                nextSelection, nextConfiguration, nextInstallations, createdAt, at);
    }

    private void requireStatus(SuiteLifecycleStatus expected) {
        if (status != expected) throw new IllegalStateException("suite instance must be " + expected);
    }
    private void requireTime(Instant at) {
        Objects.requireNonNull(at, "at cannot be null");
        if (at.isBefore(updatedAt)) throw new IllegalArgumentException("time cannot move backwards");
    }
    private static <T> List<T> append(List<T> values, T value) {
        var next = new java.util.ArrayList<>(values);
        next.add(value);
        return List.copyOf(next);
    }
}
