package tech.kayys.numou.bos.application.lifecycle;

import org.junit.jupiter.api.Test;
import tech.kayys.numou.bos.domain.identity.SuiteInstanceId;
import tech.kayys.numou.bos.domain.model.SuiteConfigurationRevision;
import java.time.Instant;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class ManageSuiteCommandTest {
    private static final SuiteInstanceId SUITE = SuiteInstanceId.generate();
    private static final SuiteConfigurationRevision CONFIG = new SuiteConfigurationRevision(
            2, "retail/v1", "sha256:abc", "config-ref-2", Instant.parse("2026-12-01T00:00:00Z"));

    @Test void configurationIsRequiredOnlyForConfigurationAction() {
        assertThrows(IllegalArgumentException.class, () -> new ManageSuiteCommand(
                UUID.randomUUID(), SUITE, 1, SuiteLifecycleAction.UPDATE_CONFIGURATION, null));
        assertThrows(IllegalArgumentException.class, () -> new ManageSuiteCommand(
                UUID.randomUUID(), SUITE, 1, SuiteLifecycleAction.SUSPEND, CONFIG));
        assertDoesNotThrow(() -> new ManageSuiteCommand(
                UUID.randomUUID(), SUITE, 1, SuiteLifecycleAction.UPDATE_CONFIGURATION, CONFIG));
    }

    @Test void expectedRevisionMustBePositive() {
        assertThrows(IllegalArgumentException.class, () -> new ManageSuiteCommand(
                UUID.randomUUID(), SUITE, 0, SuiteLifecycleAction.SUSPEND, null));
    }
    @Test void fingerprintBindsEveryMutationFieldAndConfigurationRevisionMetadata() {
        var commandId = UUID.randomUUID();
        var original = new ManageSuiteCommand(commandId, SUITE, 1, SuiteLifecycleAction.UPDATE_CONFIGURATION, CONFIG);
        var samePayloadDifferentCommandId = new ManageSuiteCommand(
                UUID.randomUUID(), SUITE, 1, SuiteLifecycleAction.UPDATE_CONFIGURATION, CONFIG);
        var changedDigest = new SuiteConfigurationRevision(
                2, "retail/v1", "sha256:changed", "config-ref-2", CONFIG.createdAt());
        var changedPayload = new ManageSuiteCommand(
                commandId, SUITE, 1, SuiteLifecycleAction.UPDATE_CONFIGURATION, changedDigest);
        var changedRevision = new ManageSuiteCommand(
                commandId, SUITE, 2, SuiteLifecycleAction.UPDATE_CONFIGURATION, CONFIG);

        assertEquals(original.fingerprint(), samePayloadDifferentCommandId.fingerprint());
        assertNotEquals(original.fingerprint(), changedPayload.fingerprint());
        assertNotEquals(original.fingerprint(), changedRevision.fingerprint());
        assertTrue(original.fingerprint().matches("[a-f0-9]{64}"));
    }

}
