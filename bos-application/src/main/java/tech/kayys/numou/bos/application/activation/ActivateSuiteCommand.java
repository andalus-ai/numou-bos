package tech.kayys.numou.bos.application.activation;

import tech.kayys.numou.bos.domain.identity.SuiteInstanceId;
import java.util.Objects;

public record ActivateSuiteCommand(SuiteInstanceId suiteInstanceId, String hostProfile, String idempotencyKey) {
    public ActivateSuiteCommand {
        Objects.requireNonNull(suiteInstanceId);
        if (hostProfile == null || hostProfile.isBlank()) throw new IllegalArgumentException("hostProfile is required");
        if (idempotencyKey == null || idempotencyKey.trim().length() < 16 || idempotencyKey.trim().length() > 200)
            throw new IllegalArgumentException("idempotencyKey must contain 16 to 200 characters");
        hostProfile = hostProfile.trim();
        idempotencyKey = idempotencyKey.trim();
    }
}
