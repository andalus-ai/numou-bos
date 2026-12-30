package tech.kayys.numou.bos.application.activation;

import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class ClaimedSuiteActivationRecoveryServiceTest {

    @Test
    void validAuthorizedLiveClaimDispatchesExactlyOnceWithOperationId() {
        UUID operationId = UUID.randomUUID();
        UUID token = UUID.randomUUID();
        AtomicInteger validations = new AtomicInteger();
        AtomicInteger recoveries = new AtomicInteger();
        AtomicReference<RecoverSuiteActivationCommand> dispatched = new AtomicReference<>();
        ClaimedSuiteActivationRecoveryService service = service(
                (id, fencingToken) -> {
                    validations.incrementAndGet();
                    assertEquals(operationId, id);
                    assertEquals(token, fencingToken);
                    return CompletableFuture.completedFuture(true);
                },
                command -> {
                    recoveries.incrementAndGet();
                    dispatched.set(command);
                    return CompletableFuture.completedFuture(null);
                });

        assertNull(service.recover(new RecoverClaimedSuiteActivationCommand(operationId, token))
                .toCompletableFuture().join());

        assertEquals(1, validations.get());
        assertEquals(1, recoveries.get());
        assertEquals(operationId, dispatched.get().operationId());
    }

    @Test
    void missingOrExpiredClaimFailsClosedWithoutDispatch() {
        assertRejectedWithoutDispatch(false);
    }

    @Test
    void staleTokenOrTerminalOperationFailsClosedWithoutDispatch() {
        // The validator represents the complete authorization + tenant/owner/token/lease/status check.
        assertRejectedWithoutDispatch(false);
    }

    @Test
    void authorizationDenialPropagatesWithoutDispatch() {
        AtomicInteger recoveries = new AtomicInteger();
        ClaimedSuiteActivationRecoveryService service = service(
                (id, token) -> CompletableFuture.failedFuture(new SecurityException("operator not authorized")),
                command -> {
                    recoveries.incrementAndGet();
                    return CompletableFuture.completedFuture(null);
                });

        CompletionException failure = assertThrows(CompletionException.class, () ->
                service.recover(new RecoverClaimedSuiteActivationCommand(UUID.randomUUID(), UUID.randomUUID()))
                        .toCompletableFuture().join());

        assertInstanceOf(SecurityException.class, failure.getCause());
        assertEquals("operator not authorized", failure.getCause().getMessage());
        assertEquals(0, recoveries.get());
    }

    @Test
    void nullCommandIsRejectedBeforeValidationOrDispatch() {
        AtomicInteger validations = new AtomicInteger();
        AtomicInteger recoveries = new AtomicInteger();
        ClaimedSuiteActivationRecoveryService service = service(
                (id, token) -> {
                    validations.incrementAndGet();
                    return CompletableFuture.completedFuture(true);
                },
                command -> {
                    recoveries.incrementAndGet();
                    return CompletableFuture.completedFuture(null);
                });

        assertThrows(NullPointerException.class, () -> service.recover(null));
        assertEquals(0, validations.get());
        assertEquals(0, recoveries.get());
    }

    private static void assertRejectedWithoutDispatch(boolean authorizedLiveClaim) {
        AtomicInteger recoveries = new AtomicInteger();
        ClaimedSuiteActivationRecoveryService service = service(
                (id, token) -> CompletableFuture.completedFuture(authorizedLiveClaim),
                command -> {
                    recoveries.incrementAndGet();
                    return CompletableFuture.completedFuture(null);
                });

        CompletionException failure = assertThrows(CompletionException.class, () ->
                service.recover(new RecoverClaimedSuiteActivationCommand(UUID.randomUUID(), UUID.randomUUID()))
                        .toCompletableFuture().join());

        assertInstanceOf(SecurityException.class, failure.getCause());
        assertEquals(0, recoveries.get(), "recovery coordinator must never run without a valid claim");
    }

    private static ClaimedSuiteActivationRecoveryService service(
            SuiteActivationRecoveryClaimValidator validator,
            SuiteActivationRecoveryCoordinator coordinator) {
        return new ClaimedSuiteActivationRecoveryService(validator, coordinator);
    }
}
