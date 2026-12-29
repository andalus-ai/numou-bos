package tech.kayys.numou.bos.domain.model;

import org.junit.jupiter.api.Test;
import tech.kayys.numou.bos.domain.identity.PublisherId;
import tech.kayys.numou.bos.domain.identity.SuiteId;
import java.time.Instant;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class SuiteDefinitionTest {
    private static final Instant T0 = Instant.parse("2026-12-01T00:00:00Z");
    private static SuiteApplicationReference app(String id) { return new SuiteApplicationReference(id, "^1.0.0"); }
    private static SuiteDefinition draft() {
        return new SuiteDefinition(SuiteId.generate(), SuiteVersion.of("1.0.0"), PublisherId.of("andalus.ai"),
                "Retail Suite", "Retail operations", List.of(app("numou.commerce")),
                List.of(app("numou.analytics")), "retail-config/v1", SuiteDefinitionStatus.DRAFT, T0, T0);
    }

    @Test void publishedDefinitionTransitionsToDeprecatedWithoutMutatingOriginal() {
        var draft = draft();
        var published = draft.publish(T0.plusSeconds(1));
        var deprecated = published.deprecate(T0.plusSeconds(2));
        assertEquals(SuiteDefinitionStatus.DRAFT, draft.status());
        assertEquals(SuiteDefinitionStatus.PUBLISHED, published.status());
        assertEquals(SuiteDefinitionStatus.DEPRECATED, deprecated.status());
    }

    @Test void rejectsDuplicateAndRequiredOptionalOverlap() {
        assertThrows(IllegalArgumentException.class, () -> new SuiteDefinition(SuiteId.generate(),
                SuiteVersion.of("1.0.0"), PublisherId.of("andalus.ai"), "Name", "Description",
                List.of(app("numou.commerce")), List.of(app("numou.commerce")), "schema/v1",
                SuiteDefinitionStatus.DRAFT, T0, T0));
    }

    @Test void rejectsSuiteWithoutRequiredApplication() {
        assertThrows(IllegalArgumentException.class, () -> new SuiteDefinition(SuiteId.generate(),
                SuiteVersion.of("1.0.0"), PublisherId.of("andalus.ai"), "Name", "Description",
                List.of(), List.of(app("numou.analytics")), "schema/v1",
                SuiteDefinitionStatus.DRAFT, T0, T0));
    }

    @Test void semanticVersionsCompareNumericComponentsAndPrereleases() {
        assertTrue(SuiteVersion.of("1.10.0").comparePrecedence(SuiteVersion.of("1.9.9")) > 0);
        assertTrue(SuiteVersion.of("2.0.0").comparePrecedence(SuiteVersion.of("2.0.0-rc.1")) > 0);
        assertTrue(SuiteVersion.of("1.0.0-rc.10").comparePrecedence(SuiteVersion.of("1.0.0-rc.2")) > 0);
        assertThrows(IllegalArgumentException.class, () -> SuiteVersion.of("01.0.0"));
        assertThrows(IllegalArgumentException.class, () -> SuiteVersion.of("1.0.0-rc.01"));
    }
}
