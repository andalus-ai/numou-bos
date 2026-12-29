package tech.kayys.numou.bos.domain.model;

import java.util.Objects;

/** An application selected in a suite snapshot; requiredness is instance-specific. */
public record SelectedSuiteApplication(SuiteApplicationReference reference, boolean required) {
    public SelectedSuiteApplication { Objects.requireNonNull(reference, "reference cannot be null"); }
}
