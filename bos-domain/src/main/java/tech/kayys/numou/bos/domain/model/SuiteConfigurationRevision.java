package tech.kayys.numou.bos.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Metadata for an immutable configuration revision. Configuration payloads
 * and secrets live in their authorized configuration/secret stores, not here.
 */
public record SuiteConfigurationRevision(long revision, String schemaRef, String contentDigest,
                                         String externalReference, Instant createdAt) {
    public SuiteConfigurationRevision {
        if (revision < 1) throw new IllegalArgumentException("revision must be at least 1");
        schemaRef = requireText(schemaRef, "schemaRef");
        contentDigest = requireText(contentDigest, "contentDigest");
        externalReference = requireText(externalReference, "externalReference");
        Objects.requireNonNull(createdAt, "createdAt cannot be null");
    }
    private static String requireText(String value, String field) {
        Objects.requireNonNull(value, field + " cannot be null");
        value = value.trim();
        if (value.isEmpty()) throw new IllegalArgumentException(field + " cannot be blank");
        return value;
    }
}
