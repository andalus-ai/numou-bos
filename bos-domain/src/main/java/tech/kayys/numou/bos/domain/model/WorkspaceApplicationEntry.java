package tech.kayys.numou.bos.domain.model;

import java.util.Objects;

/**
 * A product-facing entry for an installed application. Permission and visibility keys are
 * hints for host policy evaluation; neither grants access nor replaces resource authorization.
 */
public record WorkspaceApplicationEntry(
        String applicationId,
        String coreInstallationId,
        String labelKey,
        String routeKey,
        String groupKey,
        int order,
        String visibilityPolicyKey) {

    public WorkspaceApplicationEntry {
        applicationId = required(applicationId, "applicationId");
        coreInstallationId = required(coreInstallationId, "coreInstallationId");
        labelKey = required(labelKey, "labelKey");
        routeKey = required(routeKey, "routeKey");
        groupKey = groupKey == null || groupKey.isBlank() ? "main" : groupKey.trim();
        if (order < 0) throw new IllegalArgumentException("order cannot be negative");
        visibilityPolicyKey = visibilityPolicyKey == null || visibilityPolicyKey.isBlank()
                ? null : visibilityPolicyKey.trim();
    }

    private static String required(String value, String name) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(name + " is required");
        return value.trim();
    }
}
