package tech.kayys.numou.bos.application.activation;

import tech.kayys.numou.bos.domain.model.ResolvedSuiteApplication;
import tech.kayys.numou.bos.domain.model.SuiteApplicationReference;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.util.List;
import java.util.concurrent.CompletionStage;

/**
 * Resolves each declared version constraint to one concrete, trusted package and verifies
 * host/capability compatibility through Numou Core. BOSS must not implement a resolver.
 */
@FunctionalInterface
public interface SuitePackageResolutionPort {
    CompletionStage<List<ResolvedSuiteApplication>> resolve(TenantId tenantId, String hostProfile,
            List<SuiteApplicationReference> applications);
}
