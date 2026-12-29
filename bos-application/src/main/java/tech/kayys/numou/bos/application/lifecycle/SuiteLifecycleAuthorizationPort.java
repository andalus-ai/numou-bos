package tech.kayys.numou.bos.application.lifecycle;

import tech.kayys.numou.bos.application.activation.SuiteActivationActor;
import tech.kayys.numou.bos.domain.model.SuiteInstance;
import java.util.concurrent.CompletionStage;

/** Checks the actor's permission for this specific lifecycle action and suite resource. */
@FunctionalInterface
public interface SuiteLifecycleAuthorizationPort {
    CompletionStage<Void> requireAllowed(SuiteActivationActor actor, SuiteInstance instance,
                                         SuiteLifecycleAction action);
}
