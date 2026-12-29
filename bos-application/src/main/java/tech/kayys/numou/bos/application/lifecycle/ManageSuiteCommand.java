package tech.kayys.numou.bos.application.lifecycle;

import tech.kayys.numou.bos.domain.identity.SuiteInstanceId;
import tech.kayys.numou.bos.domain.model.SuiteConfigurationRevision;
import java.util.Objects;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Caller supplies an expected revision and stable command ID for safe retries. */
public record ManageSuiteCommand(UUID commandId, SuiteInstanceId suiteInstanceId, long expectedRevision,
                                 SuiteLifecycleAction action, SuiteConfigurationRevision configuration) {
    public ManageSuiteCommand {
        Objects.requireNonNull(commandId, "commandId");
        Objects.requireNonNull(suiteInstanceId, "suiteInstanceId");
        Objects.requireNonNull(action, "action");
        if (expectedRevision < 1) throw new IllegalArgumentException("expectedRevision must be positive");
        if ((action == SuiteLifecycleAction.UPDATE_CONFIGURATION) != (configuration != null))
            throw new IllegalArgumentException("configuration is required only for UPDATE_CONFIGURATION");
    }
    /**
     * Stable payload identity for command-ID replay protection. The command ID itself
     * is excluded; configuration metadata is included, but no configuration secret/payload.
     */
    public String fingerprint() {
        StringBuilder canonical = new StringBuilder();
        append(canonical, suiteInstanceId.toString());
        append(canonical, Long.toString(expectedRevision));
        append(canonical, action.name());
        if (configuration == null) {
            append(canonical, "");
        } else {
            append(canonical, Long.toString(configuration.revision()));
            append(canonical, configuration.schemaRef());
            append(canonical, configuration.contentDigest());
            append(canonical, configuration.externalReference());
            append(canonical, configuration.createdAt().toString());
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by Java", impossible);
        }
    }

    private static void append(StringBuilder target, String value) {
        target.append(value.length()).append(':').append(value);
    }

}
