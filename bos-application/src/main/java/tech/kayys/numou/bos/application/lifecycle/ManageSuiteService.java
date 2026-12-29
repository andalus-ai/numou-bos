package tech.kayys.numou.bos.application.lifecycle;

import tech.kayys.numou.bos.application.activation.SuiteActivationActor;
import tech.kayys.numou.bos.application.activation.SuiteActivationActorProvider;
import tech.kayys.numou.bos.application.activation.SuiteConfigurationValidationPort;
import tech.kayys.numou.bos.domain.model.SuiteInstance;
import java.time.Clock;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/** Executes authorized, optimistic and auditable BOSS suite lifecycle commands. */
public final class ManageSuiteService {
    private final SuiteActivationActorProvider actors;
    private final SuiteLifecycleRepository suites;
    private final SuiteLifecycleAuthorizationPort authorization;
    private final SuiteConfigurationValidationPort configurations;
    private final Clock clock;

    public ManageSuiteService(SuiteActivationActorProvider actors, SuiteLifecycleRepository suites,
            SuiteLifecycleAuthorizationPort authorization, SuiteConfigurationValidationPort configurations,
            Clock clock) {
        this.actors = Objects.requireNonNull(actors);
        this.suites = Objects.requireNonNull(suites);
        this.authorization = Objects.requireNonNull(authorization);
        this.configurations = Objects.requireNonNull(configurations);
        this.clock = Objects.requireNonNull(clock);
    }

    public CompletionStage<SuiteLifecycleSaveResult> manage(ManageSuiteCommand command) {
        Objects.requireNonNull(command);
        SuiteActivationActor actor = Objects.requireNonNull(actors.currentActor(), "verified actor context");
        return suites.findReplay(actor.tenantId(), command).thenCompose(replay -> {
            if (replay.isPresent()) return CompletableFuture.completedFuture(replay.get());
            return suites.find(actor.tenantId(), command.suiteInstanceId()).thenCompose(found -> {
                if (found.isEmpty()) return CompletableFuture.failedFuture(
                        new IllegalArgumentException("suite instance was not found in the current tenant"));
                SuiteInstance current = found.get();
                if (current.revision() != command.expectedRevision())
                    return CompletableFuture.failedFuture(new IllegalStateException("suite revision conflict"));
                return authorization.requireAllowed(actor, current, command.action()).thenCompose(ignored -> {
                    SuiteInstance next;
                    try {
                        next = transition(current, command);
                    } catch (RuntimeException failure) {
                        return CompletableFuture.failedFuture(failure);
                    }
                    CompletionStage<Void> validation = command.action() == SuiteLifecycleAction.UPDATE_CONFIGURATION
                            ? configurations.validate(next) : CompletableFuture.completedFuture(null);
                    return validation.thenCompose(valid -> {
                        var audit = new SuiteLifecycleAuditRecord(command.commandId(), actor.tenantId(), current.id(),
                                actor.actorId(), actor.correlationId(), command.action(), command.fingerprint(), current.revision(),
                                next.revision(), current.status(), next.status(), next.configuration().revision(),
                                clock.instant());
                        return suites.saveWithAudit(next, current.revision(), audit);
                    });
                });
            });
        });
    }

    private SuiteInstance transition(SuiteInstance current, ManageSuiteCommand command) {
        var now = clock.instant();
        return switch (command.action()) {
            case SUSPEND -> current.suspend(now);
            case RESUME -> current.resume(now);
            case ARCHIVE -> current.beginArchive(now).archive(now);
            case UPDATE_CONFIGURATION -> current.updateConfiguration(command.configuration(), now);
        };
    }
}
