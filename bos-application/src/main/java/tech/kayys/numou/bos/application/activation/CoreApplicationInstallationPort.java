package tech.kayys.numou.bos.application.activation;

import tech.kayys.numou.bos.domain.model.CoreInstallationReference;
import tech.kayys.numou.bos.domain.model.ResolvedSuiteApplication;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.util.List;
import java.util.concurrent.CompletionStage;

/** Adapter delegates requests and status inspection to Core Application Platform. */
public interface CoreApplicationInstallationPort {
    CompletionStage<CoreInstallationReference> request(TenantId tenantId,
            ResolvedSuiteApplication application, String idempotencyKey);
    CompletionStage<Boolean> allEnabled(TenantId tenantId, List<CoreInstallationReference> installations);
}
