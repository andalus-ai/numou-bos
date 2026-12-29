package tech.kayys.numou.bos.application.validation;

import org.junit.jupiter.api.Test;
import tech.kayys.numou.bos.domain.identity.PublisherId;
import tech.kayys.numou.bos.domain.identity.SuiteId;
import tech.kayys.numou.bos.domain.model.SuiteApplicationReference;
import tech.kayys.numou.bos.domain.model.SuiteDefinition;
import tech.kayys.numou.bos.domain.model.SuiteDefinitionStatus;
import tech.kayys.numou.bos.domain.model.SuiteVersion;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class SuiteCompositionValidationServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");
    private static SuiteApplicationReference app(String id) {
        return new SuiteApplicationReference(id, "^1.0.0");
    }
    private static SuiteDefinition definition(SuiteDefinitionStatus status) {
        return new SuiteDefinition(SuiteId.generate(), SuiteVersion.of("1.2.0"),
                PublisherId.of("andalus.ai"), "Retail", "Retail suite",
                List.of(app("numou.commerce")),
                List.of(app("numou.analytics"), app("numou.crm")),
                "retail-config/v1", status, NOW, NOW);
    }

    @Test void validatesRequiredAndSelectedOptionalPackagesThroughCorePort() {
        var calls = new ArrayList<String>();
        var service = new SuiteCompositionValidationService((reference, profile) -> {
            calls.add(reference.applicationId() + "@" + profile);
            return PackageCompatibilityResult.compatible();
        });
        var report = service.validate(definition(SuiteDefinitionStatus.PUBLISHED),
                List.of("numou.analytics"), "saas");
        assertTrue(report.valid());
        assertEquals(List.of("numou.commerce@saas", "numou.analytics@saas"), calls);
    }

    @Test void reportsUnknownAndDuplicateOptionalSelectionsDeterministically() {
        var calls = new ArrayList<String>();
        var service = new SuiteCompositionValidationService((reference, profile) -> {
            calls.add(reference.applicationId());
            return PackageCompatibilityResult.compatible();
        });
        var report = service.validate(definition(SuiteDefinitionStatus.PUBLISHED),
                List.of("numou.unknown", "numou.analytics", "numou.analytics"), "saas");
        assertFalse(report.valid());
        assertEquals(2, report.errorCount());
        assertEquals(List.of("DUPLICATE_OPTIONAL_SELECTION", "OPTIONAL_APPLICATION_NOT_OFFERED"),
                report.issues().stream().map(SuiteValidationIssue::code).toList());
        assertEquals(List.of("numou.commerce", "numou.analytics"), calls);
    }

    @Test void delegatesPackageAndHostCompatibilityFailuresWithoutReimplementingResolution() {
        var service = new SuiteCompositionValidationService((reference, profile) ->
                reference.applicationId().equals("numou.commerce")
                        ? new PackageCompatibilityResult(PackageCompatibilityStatus.CAPABILITY_UNRESOLVED,
                                "Core could not resolve numou.inventory@^2.0.0")
                        : PackageCompatibilityResult.compatible());
        var report = service.validate(definition(SuiteDefinitionStatus.PUBLISHED), List.of(), "on-prem");
        assertFalse(report.valid());
        assertEquals("APPLICATION_CAPABILITY_UNRESOLVED", report.issues().getFirst().code());
        assertEquals("Core could not resolve numou.inventory@^2.0.0", report.issues().getFirst().message());
    }

    @Test void doesNotCallCoreForDraftOrDeprecatedDefinitions() {
        var calls = new ArrayList<String>();
        var service = new SuiteCompositionValidationService((reference, profile) -> {
            calls.add(reference.applicationId());
            return PackageCompatibilityResult.compatible();
        });
        var report = service.validate(definition(SuiteDefinitionStatus.DRAFT), List.of(), "saas");
        assertFalse(report.valid());
        assertEquals("SUITE_NOT_PUBLISHED", report.issues().getFirst().code());
        assertTrue(calls.isEmpty());
    }

    @Test void rejectsBlankHostProfile() {
        var service = new SuiteCompositionValidationService((reference, profile) ->
                PackageCompatibilityResult.compatible());
        assertThrows(IllegalArgumentException.class, () ->
                service.validate(definition(SuiteDefinitionStatus.PUBLISHED), List.of(), " "));
    }
}
