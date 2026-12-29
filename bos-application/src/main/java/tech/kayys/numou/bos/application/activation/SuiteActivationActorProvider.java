package tech.kayys.numou.bos.application.activation;

@FunctionalInterface
public interface SuiteActivationActorProvider {
    SuiteActivationActor currentActor();
}
