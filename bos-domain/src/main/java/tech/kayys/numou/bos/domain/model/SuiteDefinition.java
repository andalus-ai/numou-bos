package tech.kayys.numou.bos.domain.model;

import tech.kayys.numou.bos.domain.identity.PublisherId;
import tech.kayys.numou.bos.domain.identity.SuiteId;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Publisher-owned suite template. A published version is immutable; changes
 * are represented by a new SuiteVersion, never by mutating a published record.
 */
public record SuiteDefinition(
        SuiteId id,
        SuiteVersion version,
        PublisherId publisher,
        String name,
        String description,
        List<SuiteApplicationReference> requiredApplications,
        List<SuiteApplicationReference> optionalApplications,
        String configurationSchemaRef,
        SuiteDefinitionStatus status,
        Instant createdAt,
        Instant updatedAt) {

    public SuiteDefinition {
        Objects.requireNonNull(id, "id cannot be null");
        Objects.requireNonNull(version, "version cannot be null");
        Objects.requireNonNull(publisher, "publisher cannot be null");
        name = requireText(name, "name");
        description = requireText(description, "description");
        requiredApplications = List.copyOf(Objects.requireNonNull(requiredApplications, "requiredApplications cannot be null"));
        optionalApplications = List.copyOf(Objects.requireNonNull(optionalApplications, "optionalApplications cannot be null"));
        configurationSchemaRef = requireText(configurationSchemaRef, "configurationSchemaRef");
        Objects.requireNonNull(status, "status cannot be null");
        Objects.requireNonNull(createdAt, "createdAt cannot be null");
        Objects.requireNonNull(updatedAt, "updatedAt cannot be null");
        if (updatedAt.isBefore(createdAt)) throw new IllegalArgumentException("updatedAt cannot precede createdAt");
        if (requiredApplications.isEmpty()) throw new IllegalArgumentException("a suite must require at least one application");
        Set<String> ids = new HashSet<>();
        for (var ref : requiredApplications) {
            Objects.requireNonNull(ref, "required application cannot be null");
            if (!ids.add(ref.applicationId())) throw new IllegalArgumentException("duplicate application reference: " + ref.applicationId());
        }
        for (var ref : optionalApplications) {
            Objects.requireNonNull(ref, "optional application cannot be null");
            if (!ids.add(ref.applicationId())) throw new IllegalArgumentException("application cannot be both required and optional or duplicated: " + ref.applicationId());
        }
    }

    public SuiteDefinition publish(Instant at) {
        requireStatus(SuiteDefinitionStatus.DRAFT);
        requireTime(at);
        return new SuiteDefinition(id, version, publisher, name, description, requiredApplications,
                optionalApplications, configurationSchemaRef, SuiteDefinitionStatus.PUBLISHED, createdAt, at);
    }

    public SuiteDefinition deprecate(Instant at) {
        requireStatus(SuiteDefinitionStatus.PUBLISHED);
        requireTime(at);
        return new SuiteDefinition(id, version, publisher, name, description, requiredApplications,
                optionalApplications, configurationSchemaRef, SuiteDefinitionStatus.DEPRECATED, createdAt, at);
    }

    private void requireStatus(SuiteDefinitionStatus expected) {
        if (status != expected) throw new IllegalStateException("suite definition must be " + expected);
    }
    private void requireTime(Instant at) {
        Objects.requireNonNull(at, "at cannot be null");
        if (at.isBefore(updatedAt)) throw new IllegalArgumentException("time cannot move backwards");
    }
    private static String requireText(String value, String field) {
        Objects.requireNonNull(value, field + " cannot be null");
        value = value.trim();
        if (value.isEmpty()) throw new IllegalArgumentException(field + " cannot be blank");
        return value;
    }
}
