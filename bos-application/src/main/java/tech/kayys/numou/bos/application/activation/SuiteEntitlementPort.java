package tech.kayys.numou.bos.application.activation;

import tech.kayys.numou.bos.domain.model.SuiteInstance;
import java.util.concurrent.CompletionStage;

/** Customer subscription/entitlement gate, independent of actor authorization. */
@FunctionalInterface
public interface SuiteEntitlementPort {
    CompletionStage<Void> requireEntitled(SuiteActivationActor actor, SuiteInstance instance);
}
