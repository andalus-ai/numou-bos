package tech.kayys.numou.bos.domain.identity;

import tech.kayys.numou.foundation.domain.identifier.DomainId;
import java.util.Objects;
import java.util.UUID;

/** Stable identity of one tenant's configured suite instance. */
public record SuiteInstanceId(UUID value) implements DomainId<UUID> {
    public SuiteInstanceId { Objects.requireNonNull(value, "value cannot be null"); }
    public static SuiteInstanceId generate() { return new SuiteInstanceId(UUID.randomUUID()); }
    public static SuiteInstanceId of(UUID value) { return new SuiteInstanceId(value); }
    public static SuiteInstanceId fromString(String value) { return new SuiteInstanceId(UUID.fromString(value)); }
    @Override public String toString() { return value.toString(); }
}
