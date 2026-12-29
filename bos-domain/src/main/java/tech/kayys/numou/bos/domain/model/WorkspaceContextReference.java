package tech.kayys.numou.bos.domain.model;

import java.util.Objects;

/** Opaque reference to a canonical host context; BOSS does not own its lifecycle. */
public record WorkspaceContextReference(Kind kind, String reference) {
    public enum Kind { ORGANIZATION, VENTURE, HOST_WORKSPACE }

    public WorkspaceContextReference {
        Objects.requireNonNull(kind, "kind");
        if (reference == null || reference.isBlank()) throw new IllegalArgumentException("reference is required");
        reference = reference.trim();
    }
}
