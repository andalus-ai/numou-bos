package tech.kayys.numou.bos.domain.model;

import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable BOSS projection for composing an operating workspace from installed applications.
 * It is not the canonical Tenant, Organization, Venture or generic Workspace aggregate.
 */
public record BusinessWorkspaceComposition(
        UUID compositionId,
        TenantId tenantId,
        String hostWorkspaceReference,
        String suiteInstanceReference,
        List<WorkspaceContextReference> contexts,
        List<WorkspaceApplicationEntry> applications,
        long revision) {

    public BusinessWorkspaceComposition {
        Objects.requireNonNull(compositionId, "compositionId");
        Objects.requireNonNull(tenantId, "tenantId");
        hostWorkspaceReference = required(hostWorkspaceReference, "hostWorkspaceReference");
        suiteInstanceReference = suiteInstanceReference == null || suiteInstanceReference.isBlank()
                ? null : suiteInstanceReference.trim();
        contexts = List.copyOf(Objects.requireNonNull(contexts, "contexts"));
        applications = List.copyOf(Objects.requireNonNull(applications, "applications"));
        if (revision < 1) throw new IllegalArgumentException("revision must be positive");

        Set<WorkspaceContextReference> uniqueContexts = new HashSet<>(contexts);
        if (uniqueContexts.size() != contexts.size()) throw new IllegalArgumentException("duplicate workspace context");
        Set<String> appIds = new HashSet<>();
        Set<String> routes = new HashSet<>();
        for (var app : applications) {
            Objects.requireNonNull(app, "application entry");
            if (!appIds.add(app.applicationId())) throw new IllegalArgumentException("duplicate application entry");
            if (!routes.add(app.routeKey())) throw new IllegalArgumentException("duplicate route key");
        }
        applications = applications.stream()
                .sorted(Comparator.comparing(WorkspaceApplicationEntry::groupKey)
                        .thenComparingInt(WorkspaceApplicationEntry::order)
                        .thenComparing(WorkspaceApplicationEntry::applicationId))
                .toList();
    }

    private static String required(String value, String name) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(name + " is required");
        return value.trim();
    }
}
