package tech.kayys.numou.bos.domain.model;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Immutable record of the exact application package selections for an instance revision. */
public record SuiteSelectionSnapshot(long revision, List<SelectedSuiteApplication> applications, Instant capturedAt) {
    public SuiteSelectionSnapshot {
        if (revision < 1) throw new IllegalArgumentException("revision must be at least 1");
        applications = List.copyOf(Objects.requireNonNull(applications, "applications cannot be null"));
        Objects.requireNonNull(capturedAt, "capturedAt cannot be null");
        Set<String> ids = new HashSet<>();
        for (var selected : applications) {
            Objects.requireNonNull(selected, "selected application cannot be null");
            if (!ids.add(selected.reference().applicationId())) throw new IllegalArgumentException("duplicate selected application");
        }
    }

    public static SuiteSelectionSnapshot fromDefinition(SuiteDefinition definition, List<String> selectedOptionalIds, Instant at) {
        Objects.requireNonNull(definition, "definition cannot be null");
        List<String> requestedOptional = List.copyOf(Objects.requireNonNull(selectedOptionalIds, "selectedOptionalIds cannot be null"));
        Set<String> optional = Set.copyOf(requestedOptional);
        if (optional.size() != requestedOptional.size()) throw new IllegalArgumentException("optional application selection contains duplicates");
        Set<String> knownOptional = definition.optionalApplications().stream()
                .map(SuiteApplicationReference::applicationId).collect(java.util.stream.Collectors.toSet());
        if (!knownOptional.containsAll(optional)) throw new IllegalArgumentException("selection contains an application not offered as optional");
        var selected = new java.util.ArrayList<SelectedSuiteApplication>();
        definition.requiredApplications().forEach(ref -> selected.add(new SelectedSuiteApplication(ref, true)));
        definition.optionalApplications().stream().filter(ref -> optional.contains(ref.applicationId()))
                .forEach(ref -> selected.add(new SelectedSuiteApplication(ref, false)));
        return new SuiteSelectionSnapshot(1, selected, at);
    }
}
