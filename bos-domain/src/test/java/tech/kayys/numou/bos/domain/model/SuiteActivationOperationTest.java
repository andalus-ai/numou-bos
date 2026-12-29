package tech.kayys.numou.bos.domain.model;

import org.junit.jupiter.api.Test;
import tech.kayys.numou.bos.domain.identity.SuiteInstanceId;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class SuiteActivationOperationTest {
    private static final Instant T0 = Instant.parse("2026-12-01T00:00:00Z");
    private static final TenantId TENANT = TenantId.of(UUID.fromString("a0b1c2d3-e4f5-4678-9012-3456789abcde"));
    private static final SuiteInstanceId INSTANCE = SuiteInstanceId.generate();
    private static final String KEY = "a".repeat(64);
    private static List<ResolvedSuiteApplication> packages() {
        return List.of(new ResolvedSuiteApplication("numou.commerce", "1.2.0"),
                new ResolvedSuiteApplication("numou.analytics", "2.0.1"));
    }
    private static SuiteActivationOperation operation() {
        return SuiteActivationOperation.start(UUID.randomUUID(), TENANT, INSTANCE, KEY, "saas", packages(), T0);
    }

    @Test void recordsPartialProgressAndCompletesOnlyAfterAllCoreReferencesExist() {
        var operation = operation();
        var first = operation.recordInstallation(new CoreInstallationReference("numou.commerce", "core-1"), T0.plusSeconds(1));
        assertEquals(SuiteActivationOperationStatus.INSTALLING, first.status());
        assertThrows(IllegalStateException.class, () -> first.activate(T0.plusSeconds(2)));
        var second = first.recordInstallation(new CoreInstallationReference("numou.analytics", "core-2"), T0.plusSeconds(2));
        var waiting = second.waitingForEnablement(T0.plusSeconds(3));
        var active = waiting.activate(T0.plusSeconds(4));
        assertEquals(SuiteActivationOperationStatus.ACTIVE, active.status());
        assertEquals(5, active.revision());
    }

    @Test void exactReferenceReplayIsIdempotentAndConflictingReferenceIsRejected() {
        var operation = operation();
        var ref = new CoreInstallationReference("numou.commerce", "core-1");
        var recorded = operation.recordInstallation(ref, T0.plusSeconds(1));
        assertSame(recorded, recorded.recordInstallation(ref, T0.plusSeconds(2)));
        assertThrows(IllegalStateException.class, () -> recorded.recordInstallation(
                new CoreInstallationReference("numou.commerce", "core-other"), T0.plusSeconds(2)));
    }

    @Test void failureRequiresStableCodeAndCanBeRetriedWithoutLosingProgress() {
        var operation = operation().recordInstallation(
                new CoreInstallationReference("numou.commerce", "core-1"), T0.plusSeconds(1));
        var failed = operation.fail("CORE_INSTALLATION_UNAVAILABLE", T0.plusSeconds(2));
        var retry = failed.retry(T0.plusSeconds(3));
        assertEquals(SuiteActivationOperationStatus.INSTALLING, retry.status());
        assertEquals(operation.installations(), retry.installations());
        assertThrows(IllegalArgumentException.class, () -> operation.fail("temporary error", T0.plusSeconds(2)));
    }

    @Test void validatesTenantAndIdempotencyIdentity() {
        assertThrows(IllegalArgumentException.class, () -> new SuiteActivationOperation(
                UUID.randomUUID(), TENANT, INSTANCE, "not-a-hash", "saas", SuiteActivationOperationStatus.REQUESTED,
                1, packages(), List.of(), null, T0, T0));
    }
}
