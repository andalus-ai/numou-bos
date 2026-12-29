package tech.kayys.numou.bos.domain.model;

import org.junit.jupiter.api.Test;
import tech.kayys.numou.bos.domain.identity.PublisherId;
import tech.kayys.numou.bos.domain.identity.SuiteId;
import tech.kayys.numou.bos.domain.identity.SuiteInstanceId;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class SuiteInstanceTest {
    private static final Instant T0 = Instant.parse("2026-12-01T00:00:00Z");
    private static final TenantId TENANT = TenantId.of(UUID.fromString("a0b1c2d3-e4f5-4678-9012-3456789abcde"));
    private static SuiteApplicationReference app(String id) { return new SuiteApplicationReference(id, "^1.0.0"); }
    private static SuiteDefinition definition() {
        return new SuiteDefinition(SuiteId.generate(), SuiteVersion.of("1.0.0"), PublisherId.of("andalus.ai"),
                "Retail", "Retail suite", List.of(app("numou.commerce")),
                List.of(app("numou.analytics"), app("numou.crm")), "retail-config/v1",
                SuiteDefinitionStatus.PUBLISHED, T0, T0);
    }
    private static SuiteConfigurationRevision config() {
        return new SuiteConfigurationRevision(1, "retail-config/v1", "sha256:abc", "config://tenant/retail/1", T0);
    }

    @Test void capturesRequiredAndOnlySelectedOptionalApplications() {
        var definition = definition();
        var snapshot = SuiteSelectionSnapshot.fromDefinition(definition, List.of("numou.analytics"), T0.plusSeconds(1));
        assertEquals(2, snapshot.applications().size());
        assertTrue(snapshot.applications().getFirst().required());
        assertFalse(snapshot.applications().getLast().required());
        assertThrows(IllegalArgumentException.class,
                () -> SuiteSelectionSnapshot.fromDefinition(definition, List.of("numou.unknown"), T0));
        assertThrows(IllegalArgumentException.class,
                () -> SuiteSelectionSnapshot.fromDefinition(definition, List.of("numou.analytics", "numou.analytics"), T0));
    }

    @Test void activatesOnlyAfterEverySelectedApplicationHasCoreInstallationReference() {
        var definition = definition();
        var selection = SuiteSelectionSnapshot.fromDefinition(definition, List.of("numou.analytics"), T0.plusSeconds(1));
        var instance = SuiteInstance.draft(TENANT, SuiteInstanceId.generate(), definition.id(),
                definition.version(), selection, config(), T0.plusSeconds(1))
                .beginValidation(T0.plusSeconds(2)).markReady(T0.plusSeconds(3)).beginActivation(T0.plusSeconds(4));
        assertThrows(IllegalStateException.class, () -> instance.activate(T0.plusSeconds(5)));

        var firstReference = new CoreInstallationReference("numou.commerce", "core-install-1");
        var partiallyInstalled = instance.recordInstallation(firstReference, T0.plusSeconds(5));
        assertSame(partiallyInstalled, partiallyInstalled.recordInstallation(firstReference, T0.plusSeconds(6)));
        assertThrows(IllegalStateException.class, () -> partiallyInstalled.activate(T0.plusSeconds(6)));
        var fullyInstalled = partiallyInstalled.recordInstallation(
                new CoreInstallationReference("numou.analytics", "core-install-2"), T0.plusSeconds(6));
        var active = fullyInstalled.activate(T0.plusSeconds(7));
        assertEquals(SuiteLifecycleStatus.ACTIVE, active.status());
        assertEquals(7, active.revision());
        assertEquals(SuiteLifecycleStatus.ACTIVATING, instance.status());
    }

    @Test void configurationRevisionsAreMonotonicAndArchivePreservesInstallationReferences() {
        var definition = definition();
        var selection = SuiteSelectionSnapshot.fromDefinition(definition, List.of(), T0);
        var instance = SuiteInstance.draft(TENANT, SuiteInstanceId.generate(), definition.id(),
                definition.version(), selection, config(), T0)
                .beginValidation(T0.plusSeconds(1)).markReady(T0.plusSeconds(2)).beginActivation(T0.plusSeconds(3))
                .recordInstallation(new CoreInstallationReference("numou.commerce", "core-install-archive"), T0.plusSeconds(4))
                .activate(T0.plusSeconds(5)).suspend(T0.plusSeconds(6));
        var nextConfig = new SuiteConfigurationRevision(2, "retail-config/v1", "sha256:def",
                "config://tenant/retail/2", T0.plusSeconds(3));
        var configured = instance.updateConfiguration(nextConfig, T0.plusSeconds(7));
        assertEquals(2, configured.configuration().revision());
        assertThrows(IllegalArgumentException.class,
                () -> configured.updateConfiguration(config(), T0.plusSeconds(8)));
        var archived = configured.beginArchive(T0.plusSeconds(8)).archive(T0.plusSeconds(9));
        assertEquals(SuiteLifecycleStatus.ARCHIVED, archived.status());
        assertEquals(List.of(new CoreInstallationReference("numou.commerce", "core-install-archive")),
                archived.installations());
    }

    @Test void suspensionAndResumeAreExplicit() {
        var definition = definition();
        var selection = SuiteSelectionSnapshot.fromDefinition(definition, List.of(), T0);
        var instance = SuiteInstance.draft(TENANT, SuiteInstanceId.generate(), definition.id(),
                definition.version(), selection, config(), T0)
                .beginValidation(T0.plusSeconds(1)).markReady(T0.plusSeconds(2)).beginActivation(T0.plusSeconds(3))
                .recordInstallation(new CoreInstallationReference("numou.commerce", "install-1"), T0.plusSeconds(4))
                .activate(T0.plusSeconds(5));
        assertEquals(SuiteLifecycleStatus.SUSPENDED, instance.suspend(T0.plusSeconds(6)).status());
        assertEquals(SuiteLifecycleStatus.ACTIVE, instance.suspend(T0.plusSeconds(6)).resume(T0.plusSeconds(7)).status());
    }
}
