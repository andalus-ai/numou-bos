package tech.kayys.numou.bos.application.validation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import tech.kayys.numou.bos.domain.model.SuiteApplicationReference;
import tech.kayys.numou.bos.domain.model.SuiteDefinition;
import tech.kayys.numou.bos.domain.model.SuiteDefinitionStatus;

/**
 * Validates the BOSS-level selection and delegates each selected package to Core.
 * This service is deterministic and has no provisioning, entitlement or authorization side effects.
 */
public final class SuiteCompositionValidationService {
    private final ApplicationPackageCompatibilityPort compatibility;

    public SuiteCompositionValidationService(ApplicationPackageCompatibilityPort compatibility) {
        this.compatibility = Objects.requireNonNull(compatibility, "compatibility cannot be null");
    }

    public SuiteValidationReport validate(SuiteDefinition definition,
            List<String> selectedOptionalApplicationIds, String hostProfile) {
        Objects.requireNonNull(definition, "definition cannot be null");
        Objects.requireNonNull(selectedOptionalApplicationIds, "selectedOptionalApplicationIds cannot be null");
        String profile = requireText(hostProfile, "hostProfile");
        List<SuiteValidationIssue> issues = new ArrayList<>();
        if (definition.status() != SuiteDefinitionStatus.PUBLISHED) {
            issues.add(issue("SUITE_NOT_PUBLISHED", "suite.status", null,
                    "Only a published suite definition can be selected."));
            return new SuiteValidationReport(definition.id(), definition.version(), issues);
        }

        Set<String> requested = new HashSet<>();
        for (String id : selectedOptionalApplicationIds) {
            if (id == null || id.isBlank()) {
                issues.add(issue("INVALID_OPTIONAL_SELECTION", "selection.optional", null,
                        "Optional application IDs must be non-blank."));
            } else if (!requested.add(id.trim())) {
                issues.add(issue("DUPLICATE_OPTIONAL_SELECTION", "selection.optional", id.trim(),
                        "An optional application may be selected only once."));
            }
        }

        Set<String> offered = definition.optionalApplications().stream()
                .map(SuiteApplicationReference::applicationId)
                .collect(java.util.stream.Collectors.toSet());
        for (String id : requested) {
            if (!offered.contains(id)) {
                issues.add(issue("OPTIONAL_APPLICATION_NOT_OFFERED", "selection.optional." + id, id,
                        "The selected application is not offered by this suite version."));
            }
        }

        List<SuiteApplicationReference> selected = new ArrayList<>(definition.requiredApplications());
        definition.optionalApplications().stream()
                .filter(reference -> requested.contains(reference.applicationId()))
                .forEach(selected::add);
        for (SuiteApplicationReference reference : selected) {
            PackageCompatibilityResult result = Objects.requireNonNull(
                    compatibility.validate(reference, profile),
                    "Core compatibility port returned null");
            if (result.status() != PackageCompatibilityStatus.COMPATIBLE) {
                issues.add(issue(codeFor(result.status()), "applications." + reference.applicationId(),
                        reference.applicationId(), result.detail().isBlank()
                                ? defaultMessage(result.status()) : result.detail()));
            }
        }
        return new SuiteValidationReport(definition.id(), definition.version(), issues);
    }

    private static SuiteValidationIssue issue(String code, String path, String applicationId, String message) {
        return new SuiteValidationIssue(code, SuiteValidationSeverity.ERROR, path, applicationId, message);
    }
    private static String codeFor(PackageCompatibilityStatus status) {
        return switch (status) {
            case COMPATIBLE -> throw new IllegalArgumentException("compatible status has no issue code");
            case PACKAGE_NOT_FOUND -> "APPLICATION_PACKAGE_NOT_FOUND";
            case VERSION_CONSTRAINT_UNSATISFIED -> "APPLICATION_VERSION_INCOMPATIBLE";
            case CAPABILITY_UNRESOLVED -> "APPLICATION_CAPABILITY_UNRESOLVED";
            case HOST_PROFILE_UNSUPPORTED -> "HOST_PROFILE_UNSUPPORTED";
        };
    }
    private static String defaultMessage(PackageCompatibilityStatus status) {
        return switch (status) {
            case COMPATIBLE -> "";
            case PACKAGE_NOT_FOUND -> "The referenced application package is not available.";
            case VERSION_CONSTRAINT_UNSATISFIED -> "No package version satisfies the declared version constraint.";
            case CAPABILITY_UNRESOLVED -> "The package's required capabilities cannot be resolved by this host.";
            case HOST_PROFILE_UNSUPPORTED -> "The package does not support the selected host profile.";
        };
    }
    private static String requireText(String value, String field) {
        Objects.requireNonNull(value, field + " cannot be null");
        value = value.trim();
        if (value.isEmpty()) throw new IllegalArgumentException(field + " cannot be blank");
        return value;
    }
}
