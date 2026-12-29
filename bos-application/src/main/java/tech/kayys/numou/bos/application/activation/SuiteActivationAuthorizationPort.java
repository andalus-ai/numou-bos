package tech.kayys.numou.bos.application.activation;

import tech.kayys.numou.bos.domain.model.SuiteInstance;
import java.util.concurrent.CompletionStage;

/** Actor permission check; independent of subscription entitlement. */
@FunctionalInterface
public interface SuiteActivationAuthorizationPort {
    CompletionStage<Void> requireCanActivate(SuiteActivationActor actor, SuiteInstance instance);
}
