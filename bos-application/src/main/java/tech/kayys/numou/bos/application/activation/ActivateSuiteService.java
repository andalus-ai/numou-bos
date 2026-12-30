package tech.kayys.numou.bos.application.activation;

import tech.kayys.numou.bos.domain.model.CoreInstallationReference;
import tech.kayys.numou.bos.domain.model.ResolvedSuiteApplication;
import tech.kayys.numou.bos.domain.model.SuiteActivationOperation;
import tech.kayys.numou.bos.domain.model.SuiteActivationOperationStatus;
import tech.kayys.numou.bos.domain.model.SuiteInstance;
import tech.kayys.numou.bos.domain.model.SuiteLifecycleStatus;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * BOSS suite activation coordinator. Durable progress and idempotency live in
 * repositories; actual package installation and lifecycle remain in Core.
 */
public final class ActivateSuiteService implements SuiteActivationRecoveryCoordinator {
    private final SuiteActivationActorProvider actors;
    private final SuiteInstanceRepository instances;
    private final SuiteActivationOperationRepository operations;
    private final SuiteActivationAuthorizationPort authorization;
    private final SuiteEntitlementPort entitlements;
    private final SuiteConfigurationValidationPort configurations;
    private final SuitePackageResolutionPort packages;
    private final CoreApplicationInstallationPort core;
    private final Clock clock;

    public ActivateSuiteService(SuiteActivationActorProvider actors, SuiteInstanceRepository instances,
            SuiteActivationOperationRepository operations, SuiteActivationAuthorizationPort authorization,
            SuiteEntitlementPort entitlements, SuiteConfigurationValidationPort configurations,
            SuitePackageResolutionPort packages, CoreApplicationInstallationPort core, Clock clock) {
        this.actors = Objects.requireNonNull(actors);
        this.instances = Objects.requireNonNull(instances);
        this.operations = Objects.requireNonNull(operations);
        this.authorization = Objects.requireNonNull(authorization);
        this.entitlements = Objects.requireNonNull(entitlements);
        this.configurations = Objects.requireNonNull(configurations);
        this.packages = Objects.requireNonNull(packages);
        this.core = Objects.requireNonNull(core);
        this.clock = Objects.requireNonNull(clock);
    }

    public CompletionStage<SuiteActivationResult> activate(ActivateSuiteCommand command) {
        Objects.requireNonNull(command);
        SuiteActivationActor actor = Objects.requireNonNull(actors.currentActor(), "verified actor context");
        return instances.find(actor.tenantId(), command.suiteInstanceId()).thenCompose(found -> {
            if (found.isEmpty()) return CompletableFuture.failedFuture(
                    new IllegalArgumentException("suite instance was not found in the current tenant"));
            SuiteInstance instance = found.get();
            return authorization.requireCanActivate(actor, instance)
                    .thenCompose(ignored -> entitlements.requireEntitled(actor, instance))
                    .thenCompose(ignored -> configurations.validate(instance))
                    .thenCompose(ignored -> packages.resolve(actor.tenantId(), command.hostProfile(),
                            instance.selection().applications().stream().map(a -> a.reference()).toList()))
                    .thenCompose(resolved -> beginOrResume(actor, command, instance, resolved));
        });
    }

    /**
     * Resumes a persisted operation without requiring the original client idempotency key.
     * The tenant is always taken from the verified actor context and package versions come
     * exclusively from the durable operation snapshot.
     */
    @Override
    public CompletionStage<SuiteActivationResult> recover(RecoverSuiteActivationCommand command) {
        Objects.requireNonNull(command);
        SuiteActivationActor actor = Objects.requireNonNull(actors.currentActor(), "verified actor context");
        return operations.find(actor.tenantId(), command.operationId()).thenCompose(found -> {
            if (found.isEmpty()) return CompletableFuture.failedFuture(
                    new IllegalArgumentException("activation operation was not found in the current tenant"));
            SuiteActivationOperation operation = found.get();
            if (operation.status() == SuiteActivationOperationStatus.FAILED)
                return CompletableFuture.failedFuture(new IllegalStateException(
                        "failed activation requires an explicit retry policy; recovery will not silently retry it"));
            if (operation.status() == SuiteActivationOperationStatus.ACTIVE)
                return CompletableFuture.failedFuture(new IllegalStateException("activation operation is already complete"));
            return instances.find(actor.tenantId(), operation.suiteInstanceId()).thenCompose(instanceFound -> {
                if (instanceFound.isEmpty()) return CompletableFuture.failedFuture(
                        new IllegalStateException("activation suite instance no longer exists"));
                SuiteInstance instance = instanceFound.get();
                var selectedIds = instance.selection().applications().stream()
                        .map(a -> a.reference().applicationId()).collect(java.util.stream.Collectors.toSet());
                var snapshotIds = operation.packages().stream().map(ResolvedSuiteApplication::applicationId)
                        .collect(java.util.stream.Collectors.toSet());
                if (operation.packages().size() != selectedIds.size() || !snapshotIds.equals(selectedIds))
                    return CompletableFuture.failedFuture(new IllegalStateException(
                            "stored activation package snapshot does not match the suite selection"));
                return authorization.requireCanActivate(actor, instance)
                        .thenCompose(ignored -> entitlements.requireEntitled(actor, instance))
                        .thenCompose(ignored -> configurations.validate(instance))
                        .thenCompose(ignored -> {
                            if (instance.status() == SuiteLifecycleStatus.ACTIVE) {
                                CompletionStage<SuiteActivationOperation> reconciled =
                                        CompletableFuture.completedFuture(operation);
                                for (CoreInstallationReference reference : instance.installations()) {
                                    reconciled = reconciled.thenCompose(current ->
                                            persistOperationReference(current, reference));
                                }
                                return reconciled.thenCompose(withReferences ->
                                        core.allEnabled(actor.tenantId(), instance.installations()).thenCompose(enabled -> {
                                            if (!enabled) return CompletableFuture.failedFuture(new IllegalStateException(
                                                    "suite is ACTIVE but Core no longer reports every referenced installation enabled"));
                                            SuiteActivationOperation active = withReferences.activate(clock.instant());
                                            return operations.save(active, withReferences.revision()).thenApply(saved ->
                                                    new SuiteActivationResult(SuiteActivationResult.Outcome.REPLAYED,
                                                            instance, saved));
                                        }));
                            }
                            if (instance.status() != SuiteLifecycleStatus.READY
                                    && instance.status() != SuiteLifecycleStatus.ACTIVATING)
                                return CompletableFuture.failedFuture(new IllegalStateException(
                                        "suite must be READY, ACTIVATING or ACTIVE for recovery; actual state is " + instance.status()));
                            return prepareInstance(instance).thenCompose(ready ->
                                    requestMissing(actor, ready, operation, false));
                        });
            });
        });
    }

    private CompletionStage<SuiteActivationResult> beginOrResume(SuiteActivationActor actor,
            ActivateSuiteCommand command, SuiteInstance initial, List<ResolvedSuiteApplication> resolved) {
        List<ResolvedSuiteApplication> selected = List.copyOf(Objects.requireNonNull(resolved));
        var expectedIds = initial.selection().applications().stream().map(a -> a.reference().applicationId())
                .collect(java.util.stream.Collectors.toSet());
        var resolvedIds = selected.stream().map(ResolvedSuiteApplication::applicationId)
                .collect(java.util.stream.Collectors.toSet());
        if (selected.size() != expectedIds.size() || !resolvedIds.equals(expectedIds))
            return CompletableFuture.failedFuture(new IllegalStateException(
                    "Core resolver must return exactly one concrete package for every selected application"));

        Instant now = clock.instant();
        String keyHash = sha256(command.idempotencyKey());
        SuiteActivationOperation candidate = SuiteActivationOperation.start(UUID.randomUUID(), actor.tenantId(),
                initial.id(), keyHash, command.hostProfile(), selected, now);
        return operations.createIfAbsent(candidate).thenCompose(created -> {
            SuiteActivationOperation operation = created.operation();
            if (!operation.tenantId().equals(actor.tenantId())
                    || !operation.suiteInstanceId().equals(initial.id())
                    || !operation.idempotencyKeyHash().equals(keyHash)
                    || !operation.hostProfile().equals(command.hostProfile()))
                return CompletableFuture.failedFuture(new IllegalStateException("idempotency key belongs to another activation"));
            CompletionStage<SuiteActivationOperation> operationStage = operation.status() == SuiteActivationOperationStatus.FAILED
                    ? operations.save(operation.retry(clock.instant()), operation.revision())
                    : CompletableFuture.completedFuture(operation);
            return operationStage.thenCompose(resumed -> {
                if (initial.status() == SuiteLifecycleStatus.ACTIVE) {
                    // Recover the crash window where the suite was persisted ACTIVE but the
                    // operation's final references/status were not yet committed.
                    CompletionStage<SuiteActivationOperation> recovered = CompletableFuture.completedFuture(resumed);
                    for (CoreInstallationReference reference : initial.installations()) {
                        recovered = recovered.thenCompose(current ->
                                persistOperationReference(current, reference));
                    }
                    return recovered.thenCompose(withReferences ->
                            core.allEnabled(actor.tenantId(), initial.installations()).thenCompose(enabled -> {
                                if (!enabled) return CompletableFuture.failedFuture(
                                        new IllegalStateException("suite is ACTIVE but Core no longer reports every referenced installation enabled"));
                                SuiteActivationOperation completed = withReferences.status()
                                        == SuiteActivationOperationStatus.ACTIVE
                                        ? withReferences : withReferences.activate(clock.instant());
                                CompletionStage<SuiteActivationOperation> saved = completed == withReferences
                                        ? CompletableFuture.completedFuture(withReferences)
                                        : operations.save(completed, withReferences.revision());
                                return saved.thenApply(op -> new SuiteActivationResult(
                                        SuiteActivationResult.Outcome.REPLAYED, initial, op));
                            }));
                }
                return prepareInstance(initial).thenCompose(ready ->
                        requestMissing(actor, ready, resumed, created.created()));
            });
        });
    }

    private CompletionStage<SuiteInstance> prepareInstance(SuiteInstance instance) {
        if (instance.status() == SuiteLifecycleStatus.ACTIVATING) return CompletableFuture.completedFuture(instance);
        if (instance.status() != SuiteLifecycleStatus.READY)
            return CompletableFuture.failedFuture(new IllegalStateException(
                    "suite must be READY or already ACTIVATING; actual state is " + instance.status()));
        SuiteInstance next = instance.beginActivation(clock.instant());
        return instances.save(next, instance.revision());
    }

    private CompletionStage<SuiteActivationResult> requestMissing(SuiteActivationActor actor,
            SuiteInstance instance, SuiteActivationOperation operation, boolean created) {
        CompletionStage<State> chain = CompletableFuture.completedFuture(new State(instance, operation));
        for (ResolvedSuiteApplication application : operation.packages()) {
            chain = chain.thenCompose(state -> requestOne(actor, state, application));
        }
        return chain.thenCompose(state -> core.allEnabled(actor.tenantId(), state.instance().installations())
                .thenCompose(enabled -> {
                    if (!enabled) {
                        SuiteActivationOperation waiting = state.operation().status()
                                == SuiteActivationOperationStatus.WAITING_FOR_ENABLEMENT
                                ? state.operation() : state.operation().waitingForEnablement(clock.instant());
                        CompletionStage<SuiteActivationOperation> saved = waiting == state.operation()
                                ? CompletableFuture.completedFuture(waiting)
                                : operations.save(waiting, state.operation().revision());
                        return saved.thenApply(op -> new SuiteActivationResult(
                                created ? SuiteActivationResult.Outcome.PENDING_INSTALLATIONS
                                        : SuiteActivationResult.Outcome.REPLAYED, state.instance(), op));
                    }
                    SuiteInstance active = state.instance().activate(clock.instant());
                    return instances.save(active, state.instance().revision()).thenCompose(savedInstance -> {
                        SuiteActivationOperation completed = state.operation().activate(clock.instant());
                        return operations.save(completed, state.operation().revision()).thenApply(savedOperation ->
                                new SuiteActivationResult(created ? SuiteActivationResult.Outcome.ACTIVE
                                        : SuiteActivationResult.Outcome.REPLAYED, savedInstance, savedOperation));
                    });
                }));
    }

    private CompletionStage<State> requestOne(SuiteActivationActor actor, State state,
            ResolvedSuiteApplication application) {
        var existing = state.instance().installations().stream()
                .filter(ref -> ref.applicationId().equals(application.applicationId())).findFirst();
        CompletionStage<CoreInstallationReference> requested;
        if (existing.isPresent()) {
            requested = CompletableFuture.completedFuture(existing.get());
        } else {
            String key = sha256(state.operation().id() + ":" + application.applicationId());
            requested = core.request(actor.tenantId(), application, key);
        }
        return requested.thenCompose(reference -> {
            SuiteInstance nextInstance = state.instance();
            if (nextInstance.installations().stream().noneMatch(r -> r.applicationId().equals(reference.applicationId()))) {
                nextInstance = nextInstance.recordInstallation(reference, clock.instant());
                SuiteInstance toSave = nextInstance;
                return instances.save(toSave, state.instance().revision()).thenCompose(savedInstance ->
                        persistOperationReference(state.operation(), reference).thenApply(savedOperation ->
                                new State(savedInstance, savedOperation)));
            }
            SuiteInstance unchanged = state.instance();
            return persistOperationReference(state.operation(), reference)
                    .thenApply(savedOperation -> new State(unchanged, savedOperation));
        });
    }

    private CompletionStage<SuiteActivationOperation> persistOperationReference(
            SuiteActivationOperation operation, CoreInstallationReference reference) {
        var existing = operation.installations().stream()
                .filter(r -> r.applicationId().equals(reference.applicationId())).findFirst();
        if (existing.isPresent()) {
            if (!existing.get().equals(reference))
                return CompletableFuture.failedFuture(new IllegalStateException("Core returned conflicting installation identity"));
            return CompletableFuture.completedFuture(operation);
        }
        SuiteActivationOperation next = operation.recordInstallation(reference, clock.instant());
        return operations.save(next, operation.revision());
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by Java", impossible);
        }
    }

    private record State(SuiteInstance instance, SuiteActivationOperation operation) {}
}
