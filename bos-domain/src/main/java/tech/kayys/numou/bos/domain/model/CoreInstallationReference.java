package tech.kayys.numou.bos.domain.model;

import java.util.Objects;

/**
 * Opaque reference to an authoritative Core Application Platform installation.
 * BOSS stores no installation state, worker lease or provisioning outcome here.
 */
public record CoreInstallationReference(String applicationId, String installationId) {
    public CoreInstallationReference {
        Objects.requireNonNull(applicationId, "applicationId cannot be null");
        Objects.requireNonNull(installationId, "installationId cannot be null");
        applicationId = applicationId.trim();
        installationId = installationId.trim();
        if (applicationId.isEmpty() || installationId.isEmpty()) throw new IllegalArgumentException("installation reference values cannot be blank");
    }
}
