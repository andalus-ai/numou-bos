package tech.kayys.numou.bos.domain.identity;

import tech.kayys.numou.foundation.domain.identifier.DomainId;
import java.util.Objects;
import java.util.UUID;

/** Stable identity of a reusable business-suite definition. */
public record SuiteId(UUID value) implements DomainId<UUID> {
    public SuiteId { Objects.requireNonNull(value, "value cannot be null"); }
    public static SuiteId generate() { return new SuiteId(UUID.randomUUID()); }
    public static SuiteId of(UUID value) { return new SuiteId(value); }
    public static SuiteId fromString(String value) { return new SuiteId(UUID.fromString(value)); }
    @Override public String toString() { return value.toString(); }
}
