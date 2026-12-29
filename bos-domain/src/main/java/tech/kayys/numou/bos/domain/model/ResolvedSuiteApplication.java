package tech.kayys.numou.bos.domain.model;

import java.util.Objects;

/** Concrete immutable package choice returned by the trusted Core resolver boundary. */
public record ResolvedSuiteApplication(String applicationId, String packageVersion) {
    public ResolvedSuiteApplication {
        applicationId = requireText(applicationId, "applicationId");
        packageVersion = requireText(packageVersion, "packageVersion");
    }
    private static String requireText(String value, String field) {
        Objects.requireNonNull(value, field);
        value = value.trim();
        if (value.isEmpty()) throw new IllegalArgumentException(field + " cannot be blank");
        return value;
    }
}
