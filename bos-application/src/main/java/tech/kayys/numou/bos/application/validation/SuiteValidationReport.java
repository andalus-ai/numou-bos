package tech.kayys.numou.bos.application.validation;

import java.util.List;
import java.util.Objects;
import tech.kayys.numou.bos.domain.identity.SuiteId;
import tech.kayys.numou.bos.domain.model.SuiteVersion;

/** Deterministically ordered, side-effect-free validation outcome. */
public record SuiteValidationReport(SuiteId suiteId, SuiteVersion suiteVersion,
        List<SuiteValidationIssue> issues) {
    public SuiteValidationReport {
        Objects.requireNonNull(suiteId, "suiteId cannot be null");
        Objects.requireNonNull(suiteVersion, "suiteVersion cannot be null");
        issues = Objects.requireNonNull(issues, "issues cannot be null").stream()
                .sorted(java.util.Comparator.comparing(SuiteValidationIssue::path)
                        .thenComparing(SuiteValidationIssue::code)
                        .thenComparing(SuiteValidationIssue::message))
                .toList();
    }
    public boolean valid() {
        return issues.stream().noneMatch(issue -> issue.severity() == SuiteValidationSeverity.ERROR);
    }
    public long errorCount() {
        return issues.stream().filter(issue -> issue.severity() == SuiteValidationSeverity.ERROR).count();
    }
}
