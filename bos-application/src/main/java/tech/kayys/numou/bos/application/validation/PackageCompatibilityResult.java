package tech.kayys.numou.bos.application.validation;

import java.util.Objects;

/** Normalized result from the Core package compatibility boundary. */
public record PackageCompatibilityResult(PackageCompatibilityStatus status, String detail) {
    public PackageCompatibilityResult {
        Objects.requireNonNull(status, "status cannot be null");
        detail = detail == null ? "" : detail.trim();
        if (status == PackageCompatibilityStatus.COMPATIBLE && !detail.isEmpty()) {
            throw new IllegalArgumentException("compatible result cannot contain an error detail");
        }
    }
    public static PackageCompatibilityResult compatible() {
        return new PackageCompatibilityResult(PackageCompatibilityStatus.COMPATIBLE, "");
    }
}
