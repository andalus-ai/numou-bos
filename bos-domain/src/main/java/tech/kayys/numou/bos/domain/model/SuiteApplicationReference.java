package tech.kayys.numou.bos.domain.model;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Reference to a Core application package. Version constraints are kept as
 * declarative strings and are interpreted by the trusted Core resolver.
 */
public record SuiteApplicationReference(String applicationId, String versionConstraint) {
    private static final Pattern ID = Pattern.compile("[a-z0-9]+(?:[.-][a-z0-9]+)*");
    public SuiteApplicationReference {
        Objects.requireNonNull(applicationId, "applicationId cannot be null");
        Objects.requireNonNull(versionConstraint, "versionConstraint cannot be null");
        applicationId = applicationId.trim();
        versionConstraint = versionConstraint.trim();
        if (!ID.matcher(applicationId).matches()) throw new IllegalArgumentException("invalid application id");
        if (versionConstraint.isBlank()) throw new IllegalArgumentException("version constraint cannot be blank");
    }
}
