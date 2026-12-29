package tech.kayys.numou.bos.application.validation;

import java.util.Objects;

/** Stable machine-readable issue code plus an operator/customer-readable explanation. */
public record SuiteValidationIssue(String code, SuiteValidationSeverity severity, String path,
        String applicationId, String message) {
    public SuiteValidationIssue {
        code = requireText(code, "code");
        Objects.requireNonNull(severity, "severity cannot be null");
        path = requireText(path, "path");
        message = requireText(message, "message");
        if (applicationId != null && applicationId.isBlank()) applicationId = null;
    }
    private static String requireText(String value, String field) {
        Objects.requireNonNull(value, field + " cannot be null");
        value = value.trim();
        if (value.isEmpty()) throw new IllegalArgumentException(field + " cannot be blank");
        return value;
    }
}
